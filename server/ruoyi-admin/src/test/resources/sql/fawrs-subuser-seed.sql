-- FA-WSRS 子账号与数据范围集成测试种子（在 fawrs-sale-seed 基础上加第二组织与受限角色）
-- 密码均 123456（bcrypt）
insert into sys_tenant (id, tenant_id, contact_user_name, contact_phone, company_name, status, del_flag, create_time)
values (900001, '100001', '张三', '13800000001', '测试企业A', '0', '0', now()),
       (900002, '100002', '李四', '13800000002', '测试企业B', '0', '0', now());

-- 租户A 组织1：商家M001 -> 门店S001 -> 王小花
insert into merchant (id, tenant_id, code, name, password, status, create_time)
values (900001, '100001', 'M001', '测试商家A1', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', now());
insert into store (id, tenant_id, merchant_id, code, name, province, city, district, password, status, create_time)
values (900001, '100001', 900001, 'S001', '测试门店A1', '浙江省', '杭州市', '西湖区', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', now());
insert into salesperson (id, tenant_id, store_id, name, password, is_default, status, create_time)
values (900001, '100001', 900001, '王小花', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '1', '0', now());

-- 租户A 组织2：商家M002 -> 门店S002 -> 陈大柱（互不可见验证用）
insert into merchant (id, tenant_id, code, name, password, status, create_time)
values (900003, '100001', 'M002', '测试商家A2', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', now());
insert into store (id, tenant_id, merchant_id, code, name, province, city, district, password, status, create_time)
values (900003, '100001', 900003, 'S002', '测试门店A2', '浙江省', '宁波市', '海曙区', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', now());
insert into salesperson (id, tenant_id, store_id, name, password, is_default, status, create_time)
values (900003, '100001', 900003, '陈大柱', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '1', '0', now());

-- 租户A 商品与条码（下单用）
insert into product (id, tenant_id, code, name, retail_price, status, create_time)
values (900001, '100001', 'KX001', '测试运动鞋', 199.00, '0', now());
insert into product_sku (id, tenant_id, product_id, color_code, color_name, size_code, size_name, create_time)
values (900001, '100001', 900001, 'BLK', '黑色', '40', '40码', now()),
       (900002, '100001', 900001, 'BLK', '黑色', '41', '41码', now());
insert into sku_barcode (id, tenant_id, sku_id, barcode, barcode_type, is_primary, create_time)
values (900001, '100001', 900001, '690000000001', 'code128', '1', now()),
       (900002, '100001', 900002, '690000000002', 'code128', '1', now());

-- 受限角色「测试代理商」：菜单=企业业务目录+工作台+商家/门店/销售查询（无计费/报表/大屏/子账号/退货）
insert into sys_role (role_id, tenant_id, role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time)
values (900101, '100001', '测试代理商', 'itagent', 9, '2', 1, 1, '0', '0', 1, now());
insert into sys_role_menu (role_id, menu_id) values (900101, 9000), (900101, 9001), (900101, 9002), (900101, 9003), (900101, 9005);
