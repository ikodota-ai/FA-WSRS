-- V13 平台子账号与代理商（M11-11.1b，模型与 11.1 同构：角色定功能、用户定数据）
-- ① user_tenant_scope 平台用户-企业数据范围授权（空集=不可见；「全部」由角色 data_scope=1 判定不落表）
-- ② platform_user_ext 平台用户扩展（tenant_quota 开户配额：名下企业数上限，-1 不限，缺省 0 不可开）
-- ③ 菜单 9109 平台子账号（平台运营目录）。新装按 V1→V13 顺序执行即可，存量库执行本文件完成迁移。

-- 1) 平台子账号-企业数据范围授权
create table user_tenant_scope (
    id               bigint      auto_increment comment '主键',
    tenant_id        varchar(20) not null       comment '租户id（行属主=平台 000000）',
    user_id          bigint      not null       comment '平台子账号用户id(sys_user)',
    scoped_tenant_id varchar(20) not null       comment '授权管理的企业租户id',
    create_by        bigint      default null   comment '创建者',
    create_time      datetime                   comment '创建时间',
    primary key (id),
    unique key uk_uts_user_tenant (user_id, scoped_tenant_id),
    key idx_uts_scoped (scoped_tenant_id)
) engine = innodb comment = '平台子账号-企业数据范围授权';

-- 2) 平台子账号扩展（开户配额）
create table platform_user_ext (
    user_id      bigint      not null            comment '平台子账号用户id(sys_user)',
    tenant_id    varchar(20) not null            comment '租户id（行属主=平台 000000）',
    tenant_quota int         not null default -1 comment '开户配额（名下企业数上限；-1 不限）',
    create_by    bigint      default null        comment '创建者',
    create_time  datetime                        comment '创建时间',
    update_time  datetime                        comment '更新时间',
    primary key (user_id)
) engine = innodb comment = '平台子账号扩展（开户配额）';

-- 3) 菜单：平台运营目录 + 平台子账号
insert into sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
values (9109, '平台子账号', 9100, 9, 'platformSubuser', 'fawrs/platform/subuser', 1, 0, 'C', '0', '0', 'fawrs:platform:subuser', 'peoples', 1, now(), '平台子账号与代理商管理（企业数据范围+开户配额）');
