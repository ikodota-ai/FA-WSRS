-- FA-WSRS 平台子账号与代理商集成测试种子：企业租户A/B + 平台受限角色 900201（菜单=平台运营目录/租户计费/支付订单/计费流水）
insert into sys_tenant (id, tenant_id, contact_user_name, contact_phone, company_name, status, del_flag, create_time)
values (900001, '100001', '张三', '13800000001', '测试企业A', '0', '0', now()),
       (900002, '100002', '李四', '13800000002', '测试企业B', '0', '0', now());

insert into sys_role (role_id, tenant_id, role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time)
values (900201, '000000', '平台测试代理商', 'itpagent', 9, '2', 1, 1, '0', '0', 1, now());
insert into sys_role_menu (role_id, menu_id) values (900201, 9100), (900201, 9101), (900201, 9103), (900201, 9104);
