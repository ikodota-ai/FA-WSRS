-- FA-WSRS 开发环境演示种子数据（fawrs 库，重复执行前需先清空业务表）
-- 两个租户（100001 企业A / 100002 企业B），密码均为 123456（bcrypt）
-- bcrypt hash 对应明文 123456

insert into sys_tenant (id, tenant_id, contact_user_name, contact_phone, company_name, status, del_flag, create_time)
values (900001, '100001', '张三', '13800000001', '测试企业A', '0', '0', now()),
       (900002, '100002', '李四', '13800000002', '测试企业B', '0', '0', now());

-- 租户A 组织：商家 -> 门店 -> 店员（王小花默认店员，李小明无密码不可登录）
insert into merchant (id, tenant_id, code, name, password, status, create_time)
values (900001, '100001', 'M001', '测试商家A1', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', now());
insert into store (id, tenant_id, merchant_id, code, name, province, city, district, address, lng, lat, password, status, create_time)
values (900001, '100001', 900001, 'S001', '测试门店A1', '浙江省', '杭州市', '西湖区', '西湖区文三路 100 号', 120.130210, 30.274890, '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', now());
insert into salesperson (id, tenant_id, store_id, name, password, is_default, status, create_time)
values (900001, '100001', 900001, '王小花', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '1', '0', now()),
       (900002, '100001', 900001, '李小明', null, '0', '0', now());

-- 租户B 组织（编码全局唯一故用不同编码，验证数据隔离）
insert into merchant (id, tenant_id, code, name, password, status, create_time)
values (900002, '100002', 'M901', '测试商家B1', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', now());
insert into store (id, tenant_id, merchant_id, code, name, province, city, district, address, lng, lat, password, status, create_time)
values (900002, '100002', 900002, 'S901', '测试门店B1', '江苏省', '南京市', '鼓楼区', '鼓楼区中山北路 50 号', 118.778240, 32.061170, '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', now());
insert into salesperson (id, tenant_id, store_id, name, password, is_default, status, create_time)
values (900003, '100002', 900002, '赵铁柱', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '1', '0', now());

-- 租户A 商品：吊牌价 199，两个 SKU 两条码
insert into product (id, tenant_id, code, name, retail_price, status, create_time)
values (900001, '100001', 'KX001', '测试运动鞋', 199.00, '0', now());
insert into product_sku (id, tenant_id, product_id, color_code, color_name, size_code, size_name, create_time)
values (900001, '100001', 900001, 'BLK', '黑色', '40', '40码', now()),
       (900002, '100001', 900001, 'BLK', '黑色', '41', '41码', now());
insert into sku_barcode (id, tenant_id, sku_id, barcode, barcode_type, is_primary, create_time)
values (900001, '100001', 900001, '690000000001', 'code128', '1', now()),
       (900002, '100001', 900002, '690000000002', 'code128', '1', now());

-- 租户B 商品：同条码 690000000001 吊牌价 299（验证条码按租户解析）
insert into product (id, tenant_id, code, name, retail_price, status, create_time)
values (900002, '100002', 'KX001', 'B家运动鞋', 299.00, '0', now());
insert into product_sku (id, tenant_id, product_id, color_code, color_name, size_code, size_name, create_time)
values (900003, '100002', 900002, 'WHT', '白色', '42', '42码', now());
insert into sku_barcode (id, tenant_id, sku_id, barcode, barcode_type, is_primary, create_time)
values (900003, '100002', 900003, '690000000001', 'code128', '1', now());

-- 租户A 演示子账号（M11-11.1）：代理商角色（菜单=商家/门店/销售查询）+ agent01/123456（数据范围=商家 M001=900001）
insert into sys_role (role_id, tenant_id, role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time)
values (900010, '100001', '代理商', 'agent', 2, '2', 1, 1, '0', '0', 1, now());
insert into sys_role_menu (role_id, menu_id) values (900010, 9000), (900010, 9002), (900010, 9003), (900010, 9005);
insert into sys_user (user_id, tenant_id, dept_id, user_name, nick_name, user_type, password, status, del_flag, create_by, create_time)
values (900010, '100001', 900001, 'agent01', '代理商小李', 'sys_user', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', '0', 1, now());
insert into sys_user_role (user_id, role_id) values (900010, 900010);
insert into user_merchant_scope (tenant_id, user_id, merchant_id, create_by, create_time) values ('100001', 900010, 900001, 1, now());

-- 平台演示代理商（M11-11.1b）：pagent01/123456（角色「平台代理商」菜单=租户计费/支付订单/计费流水，企业范围=100001，开户配额=2）
insert into sys_role (role_id, tenant_id, role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time)
values (900020, '000000', '平台代理商', 'pagent', 9, '2', 1, 1, '0', '0', 1, now());
insert into sys_role_menu (role_id, menu_id) values (900020, 9100), (900020, 9101), (900020, 9103), (900020, 9104);
insert into sys_user (user_id, tenant_id, dept_id, user_name, nick_name, user_type, password, status, del_flag, create_by, create_time)
values (900020, '000000', 103, 'pagent01', '平台代理商小赵', 'sys_user', '$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.', '0', '0', 1, now());
insert into sys_user_role (user_id, role_id) values (900020, 900020);
insert into user_tenant_scope (tenant_id, user_id, scoped_tenant_id, create_by, create_time) values ('000000', 900020, '100001', 1, now());
insert into platform_user_ext (user_id, tenant_id, tenant_quota, create_by, create_time) values (900020, '000000', 2, 1, now());

-- M11-11.3 活码演示：企业A 夏季扫码领红包活动（启用，2026 全年窗，固定 1 元）+ 演示批次 + 3 个唯一码
insert into qrcode_activity (id, tenant_id, name, status, claim_start_time, claim_end_time, reward_rule, per_user_limit, budget_limit_fen, budget_used_fen, trace_config, remark, create_by, create_time)
values (900001, '100001', '夏季扫码领红包（演示）', '1', '2026-01-01 00:00:00', '2026-12-31 23:59:59', '{"type":"fixed","amountFen":100}', 1, 100000, 0, '{"brand":true,"merchant":true,"store":true,"reportTime":true}', '开发演示活动', 1, now());
insert into qrcode_batch (id, tenant_id, activity_id, batch_name, source_file, total_rows, success_rows, fail_rows, create_by, create_time)
values (900001, '100001', 900001, 'B202610（演示）', 'dev-seed', 1, 1, 0, 1, now());
insert into qrcode_unique_code (tenant_id, unique_value, barcode, seq_num, seq_len, activity_id, batch_id, status, create_time)
values ('100001', '6900000000010001', '690000000001', 1, 4, 900001, 900001, '0', now()),
       ('100001', '6900000000010002', '690000000001', 2, 4, 900001, 900001, '0', now()),
       ('100001', '6900000000010003', '690000000001', 3, 4, 900001, 900001, '0', now());
