-- FA-WSRS 活码域集成测试种子：双企业租户 + 受限角色 900301（无活码菜单）+ 受限用户 itqr
insert into sys_tenant (id, tenant_id, contact_user_name, contact_phone, company_name, status, del_flag, create_time)
values (900001, '100001', '张三', '13800000001', '测试企业A', '0', '0', now()),
       (900002, '100002', '李四', '13800000002', '测试企业B', '0', '0', now());

-- 受限角色「活码受限角色」：菜单=企业业务目录+工作台（无 9013 活码营销）
insert into sys_role (role_id, tenant_id, role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time)
values (900301, '100001', '活码受限角色', 'itqr', 9, '2', 1, 1, '0', '0', 1, now());
insert into sys_role_menu (role_id, menu_id) values (900301, 9000), (900301, 9001);
insert into sys_user (user_id, tenant_id, dept_id, user_name, nick_name, user_type, password, status, del_flag, create_time)
values (900301, '100001', 900001, 'itqr', '活码受限用户', 'sys_user', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', '0', now());
insert into sys_user_role (user_id, role_id) values (900301, 900301);
