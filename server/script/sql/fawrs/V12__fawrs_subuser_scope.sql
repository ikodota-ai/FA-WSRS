-- V12 子账号与数据范围（M11-11.1，PLAN.md「11.1 设计」）
-- ① 用户级商家/门店数据范围授权表（角色定功能、用户定数据；空集=不可见，「全部」由角色 data_scope=1 判定不落表）
-- ② 菜单 9012 子账号管理（企业业务目录）
-- ③ 套餐 900001 调整：去掉 100 用户管理（统一子账号页建人，避免「框架页建人没数据范围」陷阱）、加 9012、补角色管理按钮 1008-1012
-- ④ 存量企业管理员角色 900001/900002 role_menu 同步。新装按 V1→V12 顺序执行即可，存量库执行本文件完成迁移。

-- 1) 子账号-商家数据范围授权
create table user_merchant_scope (
    id          bigint      auto_increment comment '主键',
    tenant_id   varchar(20) not null       comment '租户id',
    user_id     bigint      not null       comment '子账号用户id(sys_user)',
    merchant_id bigint      not null       comment '授权商家id',
    create_by   bigint      default null   comment '创建者',
    create_time datetime                   comment '创建时间',
    primary key (id),
    unique key uk_ums_user_merchant (user_id, merchant_id),
    key idx_ums_tenant (tenant_id),
    key idx_ums_merchant (merchant_id)
) engine = innodb comment = '子账号-商家数据范围授权';

-- 2) 子账号-门店数据范围授权（与商家授权并集语义：可见=授权商家全部数据 ∪ 授权门店数据）
create table user_store_scope (
    id          bigint      auto_increment comment '主键',
    tenant_id   varchar(20) not null       comment '租户id',
    user_id     bigint      not null       comment '子账号用户id(sys_user)',
    store_id    bigint      not null       comment '授权门店id',
    create_by   bigint      default null   comment '创建者',
    create_time datetime                   comment '创建时间',
    primary key (id),
    unique key uk_uss_user_store (user_id, store_id),
    key idx_uss_tenant (tenant_id),
    key idx_uss_store (store_id)
) engine = innodb comment = '子账号-门店数据范围授权';

-- 3) 菜单：企业业务目录 + 子账号管理
insert into sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
values (9012, '子账号管理', 9000, 12, 'subuser', 'fawrs/subuser/index', 1, 0, 'C', '0', '0', 'fawrs:subuser:list', 'peoples', 1, now(), '企业子账号与数据范围管理');

-- 4) 套餐 900001：去 100 用户管理、加 9012、补角色管理按钮 1008-1012
update sys_tenant_package
set menu_ids = '1,101,1008,1009,1010,1011,1012,9000,9001,9002,9003,9004,9005,9006,9007,9008,9009,9010,9011,9012'
where package_id = 900001;

-- 5) 存量企业管理员角色同步：去用户管理（及按钮）、加 9012 + 角色按钮
delete from sys_role_menu
where role_id in (900001, 900002)
  and menu_id in (100, 1001, 1002, 1003, 1004, 1005, 1006, 1007);

insert into sys_role_menu (role_id, menu_id)
select rr.role_id, mm.menu_id
from (select 900001 as role_id union all select 900002) rr
         join (select 9012 as menu_id
               union all select 1008 union all select 1009
               union all select 1010 union all select 1011 union all select 1012) mm
where not exists (select 1 from sys_role_menu rm
                  where rm.role_id = rr.role_id and rm.menu_id = mm.menu_id);

-- 6) 术语收尾（V11 遗漏）：演示部门与管理员昵称改「企业」
update sys_dept set dept_name = '测试企业A' where dept_id = 900001;
update sys_dept set dept_name = '测试企业B' where dept_id = 900002;
update sys_user set nick_name = '企业A管理员' where user_id = 900001;
update sys_user set nick_name = '企业B管理员' where user_id = 900002;
