-- V18 红包发放与防重（M11-11.6，PRD §18.9）
-- ① tenant_wework_config 租户级微信凭证（企微 corpid/secret + 企业支付商户号 + 联系我 config_id，AES 加密；
--    provider mock/wework 切换，留空=Mock 降级）
-- ② 菜单 9014 企微凭证（企业业务目录，perms fawrs:wework:config；PRD §18.10 子账号不可管租户级凭证，
--    故仅同步存量企业管理员角色 900001/900002，不进子账号演示角色）
-- 新装按 V1→V18 顺序执行即可，存量库执行本文件完成迁移。

-- 1) 租户级微信凭证
create table tenant_wework_config (
    id                bigint       auto_increment comment '主键',
    tenant_id         varchar(20)  not null       comment '租户id（行属主企业）',
    provider          varchar(10)  not null default 'mock' comment '发放通道（mock模拟/wework企业微信）',
    corp_id           varchar(64)  null           comment '企业微信 corpid',
    corp_secret_enc   varchar(500) null           comment '企微应用 secret（AES 加密存储）',
    mch_id            varchar(32)  null           comment '企业支付商户号（企微绑定的微信支付商户号）',
    api_v3_key_enc    varchar(500) null           comment '微信支付 APIv3 密钥（AES 加密存储）',
    contact_config_id varchar(64)  null           comment '企微「联系我」活码 config_id',
    contact_qr_url    varchar(255) null           comment '「联系我」二维码图片URL（落地页展示）',
    remark            varchar(500) null           comment '备注',
    create_time       datetime     null           comment '创建时间',
    update_time       datetime     null           comment '更新时间',
    primary key (id),
    unique key uk_twc_tenant (tenant_id)
) engine = innodb comment = '租户级微信凭证（活码领奖链路）';

-- 2) 菜单 9014 企微凭证
insert into sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
values (9014, '企微凭证', 9000, 14, 'wework-config', 'fawrs/wework/config', 1, 0, 'C', '0', '0', 'fawrs:wework:config', 'wechat', 1, now(), '租户级微信凭证：企微 corpid/secret+企业支付商户号+联系我活码（AES 存储，留空=Mock 降级）');

-- 3) 套餐 900001 加 9014
update sys_tenant_package
set menu_ids = '1,101,1008,1009,1010,1011,1012,9000,9001,9002,9003,9004,9005,9006,9007,9008,9009,9010,9011,9012,9013,9014'
where package_id = 900001;

-- 4) 存量企业管理员角色同步加 9014（子账号角色不同步：PRD §18.10 子账号不可管理租户级凭证）
insert into sys_role_menu (role_id, menu_id)
select rr.role_id, 9014
from (select 900001 as role_id union all select 900002) rr
where not exists (select 1 from sys_role_menu rm
                  where rm.role_id = rr.role_id and rm.menu_id = 9014);
