-- FA-WSRS 商品导入集成测试：双企业 + 无商品菜单的受限用户
insert into sys_tenant (id, tenant_id, contact_user_name, contact_phone, company_name, status, del_flag, create_time)
values (900001, '100001', '张三', '13800000001', '测试企业A', '0', '0', now()),
       (900002, '100002', '李四', '13800000002', '测试企业B', '0', '0', now());

insert into sys_role (role_id, tenant_id, role_name, role_key, role_sort, data_scope,
                      menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time)
values (900401, '100001', '商品受限角色', 'itproduct', 9, '2', 1, 1, '0', '0', 1, now());
insert into sys_role_menu (role_id, menu_id) values (900401, 9000), (900401, 9001);
insert into sys_user (user_id, tenant_id, dept_id, user_name, nick_name, user_type, password, status, del_flag, create_time)
values (900401, '100001', 900001, 'itproduct', '商品受限用户', 'sys_user',
        '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', '0', now());
insert into sys_user_role (user_id, role_id) values (900401, 900401);
