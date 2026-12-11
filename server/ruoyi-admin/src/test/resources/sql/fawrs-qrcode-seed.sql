-- FA-WSRS 活码域集成测试种子：双企业租户 + 受限角色 900301（无活码菜单）+ 受限用户 itqr
insert into sys_tenant (id, tenant_id, contact_user_name, contact_phone, company_name, status, del_flag, create_time)
values (900001, '100001', '张三', '13800000001', '测试企业A', '0', '0', now()),
       (900002, '100002', '李四', '13800000002', '测试企业B', '0', '0', now());

insert into product (id, tenant_id, code, name, brand, retail_price, status, create_time)
values (900001, '100001', 'KX001', '测试运动鞋', '测试品牌', 199.00, '0', now()),
       (900002, '100002', 'KX001', 'B家运动鞋', '测试品牌', 299.00, '0', now());
insert into product_sku (id, tenant_id, product_id, color_code, color_name, size_code, size_name, status, create_time)
values (900001, '100001', 900001, 'BLK', '黑色', '40', '40码', '0', now()),
       (900002, '100001', 900001, 'BLK', '黑色', '41', '41码', '0', now()),
       (900003, '100002', 900002, 'WHT', '白色', '42', '42码', '0', now());
insert into sku_barcode (id, tenant_id, sku_id, barcode, barcode_type, is_primary, create_time)
values (900001, '100001', 900001, '690000000001', 'code128', '1', now()),
       (900002, '100001', 900002, '690000000002', 'code128', '1', now()),
       (900003, '100002', 900003, '690000000001', 'code128', '1', now());

-- 受限角色「活码受限角色」：菜单=企业业务目录+工作台（无 9013 活码营销）
insert into sys_role (role_id, tenant_id, role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time)
values (900301, '100001', '活码受限角色', 'itqr', 9, '2', 1, 1, '0', '0', 1, now());
insert into sys_role_menu (role_id, menu_id) values (900301, 9000), (900301, 9001);
insert into sys_user (user_id, tenant_id, dept_id, user_name, nick_name, user_type, password, status, del_flag, create_time)
values (900301, '100001', 900001, 'itqr', '活码受限用户', 'sys_user', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', '0', now());
insert into sys_user_role (user_id, role_id) values (900301, 900301);
