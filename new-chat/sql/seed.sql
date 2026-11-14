USE saas;

INSERT INTO tenant (id, code, name, mini_appid) VALUES
  (1, 'demo', '演示鞋业', 'wx0000000000000001');

-- 门店登录密码为占位值：导入后请执行
--   php backend/tools/reset_store_password.php HZ0001 123456
INSERT INTO store (tenant_id, code, name, province, city, district, login_password) VALUES
  (1, 'HZ0001', '杭州万象城店', '浙江', '杭州', '余杭区', '__SET_VIA_RESET_SCRIPT__');

INSERT INTO salesperson (store_id, name, is_default) VALUES (1, '小张', 1);

-- 批发商后台账号为占位值：导入后请执行
--   php backend/tools/reset_admin_password.php admin 123456
INSERT INTO user (tenant_id, role, username, password_hash) VALUES
  (1, 'tenant', 'admin', '__SET_VIA_RESET_SCRIPT__');

INSERT INTO product (tenant_id, code, name, category, retail_price) VALUES
  (1, 'T1001', '圆领T恤', 'T恤', 199.00),
  (1, 'K2002', '休闲长裤', '裤装', 299.00);

INSERT INTO product_sku (tenant_id, product_id, color_code, color_name, size_code, size_name, sku_code, barcode) VALUES
  (1, 1, '01', '红色', '01', 'S', 'T1001-01-01', '10010101'),
  (1, 1, '01', '红色', '02', 'M', 'T1001-01-02', '10010102'),
  (1, 2, '02', '黑色', '02', 'M', 'K2002-02-02', '20020102');

INSERT INTO tenant_account (tenant_id, balance_items, total_items, unit_price) VALUES
  (1, 1000, 1000, 0.20);

-- 平台运营端账号（总后台）为占位值：导入后请执行
--   php backend/tools/reset_platform_password.php root 123456
INSERT INTO user (role, username, password_hash) VALUES
  ('platform', 'root', '__SET_VIA_RESET_SCRIPT__');

INSERT INTO billing_plan (name, buy_items, gift_items, pay_amount, sort) VALUES
  ('买500送50', 500, 50, 100.00, 1),
  ('买1000送200', 1000, 200, 200.00, 2),
  ('买5000送1500', 5000, 1500, 1000.00, 3);

-- 厂家端（品牌方）
INSERT INTO factory (id, name) VALUES (1, '博翔品牌');
UPDATE tenant SET factory_id = 1 WHERE id = 1;

-- 厂家端账号为占位值：导入后请执行
--   php backend/tools/reset_factory_password.php factory 123456
INSERT INTO user (factory_id, role, username, password_hash) VALUES
  (1, 'factory', 'factory', '__SET_VIA_RESET_SCRIPT__');
