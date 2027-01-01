-- V45 演示企业 990424 与平台代操作
-- 1) 平台代操作审计；2) 独立权限点；3) 演示配置指向 990424。
-- 平台 demo 账号仅在 990424 已存在时恢复，避免全新 OEM 环境产生公开演示账号。

create table if not exists platform_impersonation_log (
    id                  bigint       not null comment '审计ID（雪花ID）',
    tenant_id           varchar(20)  not null default '000000' comment '平台租户',
    platform_user_id    bigint       not null comment '平台操作人用户ID',
    platform_username   varchar(64)  not null comment '平台操作人账号',
    target_tenant_id    varchar(20)  not null comment '目标企业编号',
    target_user_id      bigint       not null comment '目标企业用户ID',
    target_username     varchar(64)  not null comment '目标企业用户账号',
    reason              varchar(255) null comment '进入原因',
    ip                  varchar(64)  null comment '来源IP',
    user_agent          varchar(500) null comment 'User-Agent',
    status              varchar(16)  not null default 'ACTIVE' comment 'ACTIVE/EXITED',
    expire_time         datetime     not null comment '代操作 token 到期时间',
    logout_time         datetime     null comment '退出时间',
    create_time         datetime     not null comment '进入时间',
    update_time         datetime     null comment '更新时间',
    primary key (id),
    key idx_pil_platform_time (platform_user_id, create_time),
    key idx_pil_target_time (target_tenant_id, create_time),
    key idx_pil_status (status, expire_time)
) engine = innodb default charset = utf8mb4 comment = '平台代操作审计';

insert ignore into sys_menu
    (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
values
    (9111, '进入企业', 9101, 11, '', null, 1, 0, 'F', '0', '0', 'fawrs:platform:impersonate', '#', 1, now(), '以目标企业管理员身份短期代操作'),
    (9112, '演示数据重置', 9101, 12, '', null, 1, 0, 'F', '0', '0', 'fawrs:platform:demoReset', '#', 1, now(), '重置 990424 演示业务数据');

update sys_config
set config_value = '990424', update_time = now()
where tenant_id = '000000' and config_key = 'fawrs.demo.tenants'
  and exists (select 1 from sys_tenant where tenant_id = '990424');

update sys_config
set config_value = '04:00', update_time = now()
where tenant_id = '000000' and config_key = 'fawrs.demo.reset-time'
  and exists (select 1 from sys_tenant where tenant_id = '990424');

-- 仅在演示企业存在时恢复平台只读 demo（密码保持 V21 的 123456 哈希；不重置已有用户密码）。
insert ignore into sys_role
    (role_id, tenant_id, role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time, remark)
select 900021, '000000', '平台演示只读', 'pdemo', 3, '2', 1, 1, '0', '0', 1, now(),
       '仅可查看演示企业 990424；写操作由演示只读拦截器拒绝'
from sys_tenant where tenant_id = '990424';

insert ignore into sys_user
    (user_id, tenant_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, create_by, create_time, remark)
select 900021, '000000', 103, 'demo', '平台演示（只读）', 'sys_user', '', '', '0', null,
       '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.',
       '0', '0', 1, now(), '平台演示只读账号（demo/123456），数据范围仅 990424'
from sys_tenant where tenant_id = '990424';

insert ignore into sys_user_role (user_id, role_id)
select 900021, 900021 from sys_tenant where tenant_id = '990424';

insert ignore into platform_user_ext (user_id, tenant_id, tenant_quota, create_by, create_time)
select 900021, '000000', 0, 1, now() from sys_tenant where tenant_id = '990424';

delete from user_tenant_scope where user_id = 900021;

insert ignore into user_tenant_scope (tenant_id, user_id, scoped_tenant_id, create_by, create_time)
select '000000', 900021, '990424', 1, now() from sys_tenant where tenant_id = '990424';

insert ignore into sys_role_menu (role_id, menu_id)
select 900021, menu_id from sys_menu
where menu_id in (9100, 9101, 9102, 9103, 9104, 9105, 9106, 9108, 9109, 9110, 121, 122)
  and exists (select 1 from sys_tenant where tenant_id = '990424');
