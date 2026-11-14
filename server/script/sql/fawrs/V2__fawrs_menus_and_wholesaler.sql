-- ----------------------------
-- FA-WSRS V2：批发业务菜单 + 批发商标准套餐 + 演示租户管理员账号
-- 密码统一 123456（bcrypt $2y$）
-- ----------------------------

-- 批发业务菜单域（9000-9005）
insert into sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
values (9000, '批发业务', 0, 2, 'fawrs', null, 1, 0, 'M', '0', '0', '', 'shopping', 1, now(), 'FA-WSRS 批发商业务域'),
       (9001, '业务工作台', 9000, 1, 'workbench', 'fawrs/workbench/index', 1, 0, 'C', '0', '0', 'fawrs:workbench:list', 'dashboard', 1, now(), ''),
       (9002, '商家管理', 9000, 2, 'merchant', 'fawrs/merchant/index', 1, 0, 'C', '0', '0', 'fawrs:merchant:list', 'peoples', 1, now(), ''),
       (9003, '门店管理', 9000, 3, 'store', 'fawrs/store/index', 1, 0, 'C', '0', '0', 'fawrs:store:list', 'tree', 1, now(), ''),
       (9004, '商品管理', 9000, 4, 'product', 'fawrs/product/index', 1, 0, 'C', '0', '0', 'fawrs:product:list', 'goods', 1, now(), ''),
       (9005, '销售查询', 9000, 5, 'sale', 'fawrs/sale/index', 1, 0, 'C', '0', '0', 'fawrs:sale:list', 'form', 1, now(), '');

-- 批发商标准套餐（批发业务菜单 + 本租户用户/角色管理）
insert into sys_tenant_package (package_id, package_name, menu_ids, remark, menu_check_strictly, status, del_flag, create_by, create_time)
values (900001, '批发商标准套餐', '1,100,101,9000,9001,9002,9003,9004,9005', 'FA-WSRS 批发商租户默认套餐', 1, '0', '0', 1, now());

-- 演示租户挂套餐
update sys_tenant set package_id = 900001 where tenant_id in ('100001', '100002');

-- 每租户：租户管理员角色 + 角色菜单权限
insert into sys_role (role_id, tenant_id, role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time)
values (900001, '100001', '租户管理员', 'admin', 1, '1', 1, 1, '0', '0', 1, now()),
       (900002, '100002', '租户管理员', 'admin', 1, '1', 1, 1, '0', '0', 1, now());

insert into sys_role_menu (role_id, menu_id)
select 900001, menu_id from sys_menu where menu_id in (1, 100, 101, 9000, 9001, 9002, 9003, 9004, 9005);
insert into sys_role_menu (role_id, menu_id)
select 900002, menu_id from sys_menu where menu_id in (1, 100, 101, 9000, 9001, 9002, 9003, 9004, 9005);

-- 每租户：公司部门 + 角色部门关联
insert into sys_dept (dept_id, tenant_id, parent_id, ancestors, dept_name, order_num, status, del_flag, create_by, create_time)
values (900001, '100001', 0, '0', '测试批发商A', 0, '0', '0', 1, now()),
       (900002, '100002', 0, '0', '测试批发商B', 0, '0', '0', 1, now());

insert into sys_role_dept (role_id, dept_id) values (900001, 900001), (900002, 900002);

-- 每租户：管理员账号（csa / csb，密码 123456）
insert into sys_user (user_id, tenant_id, dept_id, user_name, nick_name, user_type, password, status, del_flag, create_by, create_time)
values (900001, '100001', 900001, 'csa', '批发商A管理员', 'sys_user', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', '0', 1, now()),
       (900002, '100002', 900002, 'csb', '批发商B管理员', 'sys_user', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', '0', 1, now());

insert into sys_user_role (user_id, role_id) values (900001, 900001), (900002, 900002);

update sys_dept set leader = 900001 where dept_id = 900001;
update sys_dept set leader = 900002 where dept_id = 900002;
