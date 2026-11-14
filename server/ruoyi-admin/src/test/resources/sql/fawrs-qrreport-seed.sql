-- FA-WSRS 活码扫码上报集成测试种子（M11-11.4）
-- 企业A(100001)：商家M001/门店S001/店员王小花（默认）；商品 690000000001=199元黑40码、690000000002=199元黑41码
-- 企业B(100002)：门店S901；同条码 690000000001=299元（跨租户码验证用）
-- 密码均 123456（bcrypt）

insert into sys_tenant (id, tenant_id, contact_user_name, contact_phone, company_name, status, del_flag, create_time)
values (900001, '100001', '张三', '13800000001', '测试企业A', '0', '0', now()),
       (900002, '100002', '李四', '13800000002', '测试企业B', '0', '0', now());

insert into merchant (id, tenant_id, code, name, password, status, create_time)
values (900001, '100001', 'M001', '测试商家A1', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', now());
insert into store (id, tenant_id, merchant_id, code, name, password, status, create_time)
values (900001, '100001', 900001, 'S001', '测试门店A1', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', now());
insert into salesperson (id, tenant_id, store_id, name, password, is_default, status, create_time)
values (900001, '100001', 900001, '王小花', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '1', '0', now());

insert into merchant (id, tenant_id, code, name, password, status, create_time)
values (900002, '100002', 'M901', '测试商家B1', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', now());
insert into store (id, tenant_id, merchant_id, code, name, password, status, create_time)
values (900002, '100002', 900002, 'S901', '测试门店B1', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', now());
insert into salesperson (id, tenant_id, store_id, name, password, is_default, status, create_time)
values (900003, '100002', 900002, '赵铁柱', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '1', '0', now());

insert into product (id, tenant_id, code, name, retail_price, status, create_time)
values (900001, '100001', 'KX001', '测试运动鞋', 199.00, '0', now());
insert into product_sku (id, tenant_id, product_id, color_code, color_name, size_code, size_name, create_time)
values (900001, '100001', 900001, 'BLK', '黑色', '40', '40码', now()),
       (900002, '100001', 900001, 'BLK', '黑色', '41', '41码', now());
insert into sku_barcode (id, tenant_id, sku_id, barcode, barcode_type, is_primary, create_time)
values (900001, '100001', 900001, '690000000001', 'code128', '1', now()),
       (900002, '100001', 900002, '690000000002', 'code128', '1', now());

insert into product (id, tenant_id, code, name, retail_price, status, create_time)
values (900002, '100002', 'KX001', 'B家运动鞋', 299.00, '0', now());
insert into product_sku (id, tenant_id, product_id, color_code, color_name, size_code, size_name, create_time)
values (900003, '100002', 900002, 'WHT', '白色', '42', '42码', now());
insert into sku_barcode (id, tenant_id, sku_id, barcode, barcode_type, is_primary, create_time)
values (900003, '100002', 900003, '690000000001', 'code128', '1', now());
