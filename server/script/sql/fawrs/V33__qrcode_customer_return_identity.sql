-- V33 单码领奖、顾客身份、退货标记与完整身份审计。
-- MySQL 5.7；本文件不是幂等迁移，执行前必须运行 deploy/qrcode-v33-preflight.sql。
-- 若菜单 901303 已被其他菜单占用，下面的普通 INSERT 会因主键冲突停止，不会覆盖原菜单。

create table qrcode_wework_customer (
    id                   bigint auto_increment primary key,
    tenant_id            varchar(20)  not null comment '租户id',
    external_userid      varchar(128) not null comment '企微外部联系人id（受控展示）',
    external_userid_hash char(64)     not null comment 'external_userid 的 SHA-256',
    openid_enc           varchar(500) null comment '微信openid（AES加密）',
    openid_error         varchar(200) null comment '最近一次openid转换失败原因',
    nickname             varchar(128) null comment '企微昵称（可得时保存）',
    remark               varchar(255) null comment '企微备注（可得时保存）',
    contact_userid       varchar(64)  null comment '最近接待成员userid',
    relation_status      varchar(20)  not null default 'ADDED' comment 'ADDED/UNKNOWN，不虚构实时删除状态',
    first_bind_time      datetime     null comment '首次加微时间',
    last_seen_time       datetime     null comment '最近一次识别时间',
    create_time          datetime     null,
    update_time          datetime     null,
    unique key uk_qwwc_tenant_hash (tenant_id, external_userid_hash),
    key idx_qwwc_tenant_user (tenant_id, external_userid)
) engine = innodb default charset = utf8mb4 comment = '企业微信顾客身份';

alter table qrcode_wework_bind
    add column customer_id     bigint      null comment '顾客身份id' after id,
    add column bind_source     varchar(20) not null default 'LEGACY' comment 'ADD_EVENT/OAUTH_EXISTING/MOCK/LEGACY' after external_userid_hash,
    add column verified        char(1)     not null default '1' comment '是否已验证企微关系' after bind_source,
    add column contact_userid  varchar(64) null comment '接待成员userid' after verified,
    add column last_seen_time  datetime    null comment '最近识别时间' after create_time,
    add key idx_qwb_code_user (tenant_id, code_id, external_userid_hash);

alter table qrcode_scan_log
    add column customer_id bigint null comment '已识别的顾客身份id' after code_id;

alter table qrcode_claim_log
    add column bind_id              bigint      null comment '企微绑定id' after code_id,
    add column customer_id          bigint      null comment '顾客身份id' after bind_id,
    add column external_userid_hash char(64)    null comment '领奖顾客external_userid哈希' after customer_id,
    add key idx_qcl_tenant_user_hash (tenant_id, external_userid_hash),
    add key idx_qcl_bind (bind_id);

alter table qrcode_unique_code
    add column report_merchant_id   bigint      null comment '最近上报商家id' after report_order_no,
    add column report_store_id      bigint      null comment '最近上报门店id' after report_merchant_id,
    add column report_operator_type varchar(20) null comment '提交人类型 merchant/store/staff' after report_store_id,
    add column report_operator_id   bigint      null comment '提交人id' after report_operator_type,
    add column report_operator_name varchar(64) null comment '提交时展示名' after report_operator_id,
    add column return_flag          char(1)     not null default '0' comment '是否存在未撤销退货/作废标记' after claim_bind_id,
    add column return_time          datetime    null comment '最近退货标记时间' after return_flag,
    add column return_order_no      varchar(64) null comment '退货/作废单号' after return_time;

-- 历史绑定先补齐 hash，再按租户 + hash 归并稳定顾客身份。
update qrcode_wework_bind
set external_userid_hash = sha2(external_userid, 256)
where external_userid_hash is null
   or external_userid_hash = '';

insert into qrcode_wework_customer (
    tenant_id, external_userid, external_userid_hash, openid_enc, openid_error,
    relation_status, first_bind_time, last_seen_time, create_time, update_time
)
select tenant_id,
       max(external_userid),
       external_userid_hash,
       max(openid_enc),
       max(openid_error),
       'ADDED',
       min(create_time),
       max(create_time),
       now(),
       now()
from qrcode_wework_bind
where external_userid_hash is not null
  and external_userid_hash <> ''
group by tenant_id, external_userid_hash;

update qrcode_wework_bind b
join qrcode_wework_customer c
  on c.tenant_id = b.tenant_id
 and c.external_userid_hash = b.external_userid_hash
set b.customer_id = c.id,
    b.bind_source = 'LEGACY',
    b.verified = '1',
    b.last_seen_time = b.create_time
where b.customer_id is null;

-- 按每枚码最近一次销售码关联回填商家、门店；无法可靠确定的操作人保持为空。
update qrcode_unique_code c
join (
    select soq.code_id, soq.order_id
    from sale_order_qrcode soq
    join (
        select code_id, max(id) as latest_link_id
        from sale_order_qrcode
        group by code_id
    ) latest on latest.latest_link_id = soq.id
) link on link.code_id = c.id
join sale_order so on so.id = link.order_id
set c.report_merchant_id = so.merchant_id,
    c.report_store_id = so.store_id;

-- 仅对当前未上报码回填保守退货标记；已领取码不按整单退货数量猜测具体退货明细。
update qrcode_unique_code c
join sale_order_qrcode soq on soq.code_id = c.id
join (
    select code_id, max(id) as latest_link_id
    from sale_order_qrcode
    group by code_id
) latest on latest.latest_link_id = soq.id
join sale_order so on so.id = soq.order_id
set c.return_flag = '1',
    c.return_time = so.update_time
where c.status = '0'
  and so.status in ('voided', 'partial_returned');

-- 单码维度领奖：历史每活动限领配置统一停用，代码不再使用该字段。
update qrcode_activity set per_user_limit = 0;

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
values (
    901303, '顾客完整身份', 9013, 3, '', null, 1, 0, 'F', '0', '0',
    'fawrs:qrcode:identity', '#', 1, now(), '查看完整企微external_userid；默认列表和导出仍脱敏'
);

update sys_tenant_package
set menu_ids = concat(menu_ids, ',901303')
where package_id = 900001
  and find_in_set('9013', menu_ids)
  and not find_in_set('901303', menu_ids);

insert into sys_role_menu (role_id, menu_id)
select r.role_id, 901303
from sys_role r
where r.del_flag = '0'
  and r.tenant_id <> '000000'
  and r.role_key = 'admin'
  and not exists (
      select 1 from sys_role_menu rm
      where rm.role_id = r.role_id and rm.menu_id = 901303
  );

insert into fawrs_platform_config (config_key, config_value, remark, update_time)
values ('qrcode.claim.min_amount_fen', '100', '单码红包最低金额（分）', now())
on duplicate key update config_key = config_key;

insert into fawrs_platform_config (config_key, config_value, remark, update_time)
values ('qrcode.claim.ticket_hours', '24', '企微/OAuth顾客会话有效小时数', now())
on duplicate key update config_key = config_key;
