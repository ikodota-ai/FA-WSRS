-- V35 领奖归属员工、企微当前员工校验、unionid 留存和改派审计。
-- MySQL 5.7；本文件不是幂等迁移，执行前必须运行 deploy/qrcode-v35-preflight.sql。
-- 不修改任何溯源码状态，不清理任何租户或正式商品数据。

alter table salesperson
    add column wecom_userid varchar(128) null comment '企业微信成员userid' after name,
    add column wecom_qr_url varchar(512) null comment '员工联系我二维码兜底地址' after wecom_userid;

alter table store
    add column account_salesperson_id bigint null comment '店长账号默认领奖归属店员' after password;

alter table qrcode_activity
    add column wecom_staff_check char(1) not null default '0'
        comment '是否校验顾客添加当前领奖员工 0否1是' after claim_enabled,
    add column mall_mode varchar(16) not null default 'OFF'
        comment '商城分销检查 OFF/SHADOW/STRICT/LOOSE；V35仅OFF' after wecom_staff_check;

alter table qrcode_unique_code
    add column claim_salesperson_id bigint null comment '领奖归属店员id' after report_operator_name,
    add column claim_owner_source varchar(20) null
        comment 'SELF/STORE_DEFAULT/SELECTED/BACKFILL/MANUAL_FIX' after claim_salesperson_id,
    add column claim_owner_assigned_by bigint null comment '归属分配操作人id' after claim_owner_source,
    add column claim_owner_assigned_time datetime null comment '归属分配时间' after claim_owner_assigned_by,
    add key idx_quc_claim_owner (tenant_id, claim_salesperson_id);

alter table qrcode_claim_log
    add column claim_salesperson_id bigint null comment '本次领取时的归属店员id' after customer_id,
    add column wecom_staff_result varchar(32) null comment '当前员工企微校验结果' after claim_salesperson_id,
    add key idx_qcl_claim_owner (claim_salesperson_id);

alter table qrcode_add_intent
    add column claim_salesperson_id bigint null comment '本次加微意图对应的领奖员工' after code_id;

alter table qrcode_wework_customer
    add column unionid_enc text null comment '微信开放平台unionid（AES加密）' after external_userid_hash,
    add column unionid_hash char(64) null comment 'unionid SHA-256' after unionid_enc,
    add column unionid_appid varchar(64) null comment 'unionid所属开放平台应用AppID' after unionid_hash,
    add column unionid_fetch_time datetime null comment '最近一次获取unionid时间' after unionid_appid,
    add key idx_qwwc_unionid_hash (tenant_id, unionid_hash);

alter table tenant_wework_config
    add column open_platform_appid varchar(64) null
        comment '顾客unionid所属微信开放平台应用AppID' after corp_id;

create table qrcode_claim_owner_log (
    id                    bigint auto_increment primary key,
    tenant_id             varchar(20)  not null comment '租户id',
    code_id               bigint       not null comment '溯源码id',
    report_order_no       varchar(64)  null comment '销售单号快照',
    old_salesperson_id    bigint       null comment '原归属店员id',
    new_salesperson_id    bigint       null comment '新归属店员id',
    owner_source          varchar(20)  not null default 'MANUAL_FIX',
    change_reason         varchar(255) not null comment '补录或改派原因',
    operator_id           bigint       null comment '后台操作人id',
    operator_name         varchar(64)  null comment '后台操作人',
    trace_no              varchar(64)  not null comment '同批操作追踪号',
    create_time           datetime     null,
    key idx_qcol_tenant_code (tenant_id, code_id, id),
    key idx_qcol_order (tenant_id, report_order_no, id),
    key idx_qcol_trace (trace_no)
) engine=innodb default charset=utf8mb4 comment='溯源码领奖归属补录改派审计';

-- 仅回填能够由员工操作人、门店和租户共同确认的历史数据。
update qrcode_unique_code c
join salesperson s
  on s.id = c.report_operator_id
 and s.store_id = c.report_store_id
 and s.tenant_id = c.tenant_id
set c.claim_salesperson_id = s.id,
    c.claim_owner_source = 'BACKFILL',
    c.claim_owner_assigned_time = now()
where c.report_operator_type = 'staff'
  and c.claim_salesperson_id is null;

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
values (
    901304, '领奖归属改派', 9013, 4, '', null, 1, 0, 'F', '0', '0',
    'fawrs:qrcode:claimOwner:edit', '#', 1, now(), '支付单创建前补录或改派领奖归属员工'
);

update sys_tenant_package
set menu_ids = concat(menu_ids, ',901304')
where package_id = 900001
  and find_in_set('9013', menu_ids)
  and not find_in_set('901304', menu_ids);

insert into sys_role_menu (role_id, menu_id)
select r.role_id, 901304
from sys_role r
where r.del_flag = '0'
  and r.tenant_id <> '000000'
  and r.role_key = 'admin'
  and exists (
      select 1 from sys_role_menu rm_parent
      where rm_parent.role_id = r.role_id and rm_parent.menu_id = 9013
  )
  and not exists (
      select 1 from sys_role_menu rm
      where rm.role_id = r.role_id and rm.menu_id = 901304
  );
