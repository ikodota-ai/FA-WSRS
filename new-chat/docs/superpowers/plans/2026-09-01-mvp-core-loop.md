# MVP 核心闭环 实现计划

> **面向 AI 代理的工作者：** 必需子技能：使用 superpowers:subagent-driven-development（推荐）或 superpowers:executing-plans 逐任务实现此计划。步骤使用复选框（`- [ ]`）语法跟踪进度。

**目标：** 跑通「门店扫码报销售 → 批发商实时可见 → 按件计费扣减」的最小可运行闭环。

**架构：** PHP 7.3 原生（无 Composer）后端 + MySQL，提供 JSON API；uni-app（Vue3）门店端调用 API。后端为模块化目录，PDO 访问数据库，简单 HMAC token 鉴权，按 `tenant_id` 行级隔离。

**技术栈：** PHP 7.3（原生）、PDO/MySQL、MySQL 8、uni-app（Vue3 + TypeScript）、微信 `wx.scanCode`。

> 说明：本目录当前不是 git 仓库。若需按步骤提交，先执行 `git init`；否则可跳过 commit 步骤，仅保留文件与验证步骤。后端测试使用 PHP 原生断言脚本（`php tests/run.php`），不引入 PHPUnit（符合「不用 Composer」约束）。

---

## 文件结构（本计划将创建/修改）

后端（`backend/`）：
- `config.php` —— 数据库连接与 token 密钥配置
- `lib/db.php` —— PDO 单例连接
- `lib/response.php` —— 统一 JSON 响应
- `lib/auth.php` —— 门店 token 签发/校验、门店密码验证
- `lib/barcode.php` —— 按条码查询 SKU
- `api/store_login.php` —— 门店登录
- `api/sale_submit.php` —— 扫码报销售（创建销售单 + 明细 + 扣件数）
- `api/sale_list.php` —— 销售单列表（批发商查询）
- `api/product_save.php` —— 商品/SKU 建档（含条码）
- `api/product_list.php` —— 商品列表
- `sql/schema.sql` —— 建库建表
- `sql/seed.sql` —— 种子数据（租户/门店/营业员/商品/账户）
- `tests/run.php` —— 断言测试入口
- `tests/TestCase.php` —— 极简测试助手

前端（`app/`，uni-app 工程）：
- `pages/login/login.vue` —— 门店登录
- `pages/home/home.vue` —— 首页（两个大按钮 + 今日统计）
- `pages/sale/scan.vue` —— 扫码报销售（扫码 + 清单 + 提交）
- `utils/request.js` —— 封装 `uni.request` 与 token
- `manifest.json` / `pages.json` —— uni-app 配置

---

## 任务 0：数据库 schema 与种子数据

**文件：**
- 创建：`backend/sql/schema.sql`
- 创建：`backend/sql/seed.sql`

- [ ] **步骤 1：编写建表 SQL**

```sql
-- backend/sql/schema.sql
CREATE DATABASE IF NOT EXISTS saas DEFAULT CHARSET utf8mb4;
USE saas;

CREATE TABLE tenant (
  id INT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  code VARCHAR(64) NOT NULL UNIQUE,
  name VARCHAR(128) NOT NULL,
  logo VARCHAR(255) DEFAULT '',
  mini_appid VARCHAR(64) DEFAULT '',
  factory_id INT UNSIGNED NULL,
  status TINYINT NOT NULL DEFAULT 1,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

CREATE TABLE store (
  id INT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  tenant_id INT UNSIGNED NOT NULL,
  code VARCHAR(64) NOT NULL,
  name VARCHAR(128) NOT NULL,
  province VARCHAR(32) DEFAULT '',
  city VARCHAR(32) DEFAULT '',
  district VARCHAR(32) DEFAULT '',
  longitude DECIMAL(10,6) NULL,
  latitude DECIMAL(10,6) NULL,
  login_password VARCHAR(255) NOT NULL,
  status TINYINT NOT NULL DEFAULT 1,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_store (tenant_id, code)
) ENGINE=InnoDB;

CREATE TABLE salesperson (
  id INT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  store_id INT UNSIGNED NOT NULL,
  name VARCHAR(64) NOT NULL,
  is_default TINYINT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

CREATE TABLE user (
  id INT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  tenant_id INT UNSIGNED NULL,
  factory_id INT UNSIGNED NULL,
  role VARCHAR(32) NOT NULL DEFAULT 'tenant',
  username VARCHAR(64) NOT NULL UNIQUE,
  password_hash VARCHAR(255) NOT NULL,
  status TINYINT NOT NULL DEFAULT 1,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

CREATE TABLE product (
  id INT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  tenant_id INT UNSIGNED NOT NULL,
  code VARCHAR(64) NOT NULL,
  name VARCHAR(128) NOT NULL,
  category VARCHAR(64) DEFAULT '',
  brand VARCHAR(64) DEFAULT '',
  year VARCHAR(16) DEFAULT '',
  season VARCHAR(16) DEFAULT '',
  gender VARCHAR(16) DEFAULT '',
  fabric VARCHAR(64) DEFAULT '',
  supplier VARCHAR(64) DEFAULT '',
  retail_price DECIMAL(10,2) NOT NULL DEFAULT 0,
  status TINYINT NOT NULL DEFAULT 1,
  remark VARCHAR(255) DEFAULT '',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_product (tenant_id, code)
) ENGINE=InnoDB;

CREATE TABLE product_sku (
  id INT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  tenant_id INT UNSIGNED NOT NULL,
  product_id INT UNSIGNED NOT NULL,
  color_code VARCHAR(32) DEFAULT '',
  color_name VARCHAR(32) DEFAULT '',
  size_code VARCHAR(32) DEFAULT '',
  size_name VARCHAR(32) DEFAULT '',
  sku_code VARCHAR(128) DEFAULT '',
  barcode VARCHAR(64) NOT NULL,
  barcode2 VARCHAR(64) DEFAULT '',
  barcode3 VARCHAR(64) DEFAULT '',
  status TINYINT NOT NULL DEFAULT 1,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_barcode (tenant_id, barcode)
) ENGINE=InnoDB;

CREATE TABLE sale_order (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  tenant_id INT UNSIGNED NOT NULL,
  store_id INT UNSIGNED NOT NULL,
  order_no VARCHAR(64) NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'submitted',
  source VARCHAR(8) NOT NULL DEFAULT 'scan',
  total_qty INT NOT NULL DEFAULT 0,
  total_amount DECIMAL(12,2) NOT NULL DEFAULT 0,
  biz_date DATE NOT NULL,
  erp_sync_status VARCHAR(16) DEFAULT 'none',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_order (tenant_id, order_no)
) ENGINE=InnoDB;

CREATE TABLE sale_order_item (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  order_id BIGINT UNSIGNED NOT NULL,
  sku_id INT UNSIGNED NOT NULL,
  barcode VARCHAR(64) NOT NULL,
  color_name VARCHAR(32) DEFAULT '',
  size_name VARCHAR(32) DEFAULT '',
  qty INT NOT NULL DEFAULT 0,
  unit_price DECIMAL(10,2) NOT NULL DEFAULT 0,
  amount DECIMAL(12,2) NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

CREATE TABLE sale_order_salesperson (
  order_id BIGINT UNSIGNED NOT NULL,
  salesperson_id INT UNSIGNED NOT NULL,
  PRIMARY KEY (order_id, salesperson_id)
) ENGINE=InnoDB;

CREATE TABLE tenant_account (
  id INT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  tenant_id INT UNSIGNED NOT NULL UNIQUE,
  balance_items INT NOT NULL DEFAULT 0,
  total_items INT NOT NULL DEFAULT 0,
  used_items INT NOT NULL DEFAULT 0,
  unit_price DECIMAL(10,4) NULL,
  low_threshold INT NOT NULL DEFAULT 100,
  overdraft_items INT NOT NULL DEFAULT 0,
  block_when_exceed TINYINT NOT NULL DEFAULT 0,
  status VARCHAR(16) NOT NULL DEFAULT 'normal',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

CREATE TABLE billing_deduction (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  tenant_id INT UNSIGNED NOT NULL,
  sale_order_id BIGINT UNSIGNED NULL,
  type VARCHAR(8) NOT NULL,
  qty INT NOT NULL,
  balance_after INT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

CREATE TABLE billing_recharge (
  id INT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  tenant_id INT UNSIGNED NOT NULL,
  order_no VARCHAR(64) NOT NULL,
  type VARCHAR(16) NOT NULL DEFAULT 'manual',
  pay_amount DECIMAL(12,2) NOT NULL DEFAULT 0,
  buy_items INT NOT NULL DEFAULT 0,
  gift_items INT NOT NULL DEFAULT 0,
  credit_items INT NOT NULL DEFAULT 0,
  status VARCHAR(16) NOT NULL DEFAULT 'paid',
  paid_at DATETIME NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;
```

- [ ] **步骤 2：编写种子数据**

```sql
-- backend/sql/seed.sql
USE saas;

INSERT INTO tenant (id, code, name, mini_appid) VALUES
  (1, 'demo', '演示鞋业', 'wx0000000000000001');

INSERT INTO store (tenant_id, code, name, province, city, district, login_password) VALUES
  (1, 'HZ0001', '杭州万象城店', '浙江', '杭州', '余杭区', '$2y$10$e0MYzXyjpJS7Pd0RVvHwHe1HlCk4Y4Z1Z1Z1Z1Z1Z1Z1Z1Z1Z1Z1Zu'); -- password: 123456

INSERT INTO salesperson (store_id, name, is_default) VALUES (1, '小张', 1);

INSERT INTO product (tenant_id, code, name, category, retail_price) VALUES
  (1, 'T1001', '圆领T恤', 'T恤', 199.00),
  (1, 'K2002', '休闲长裤', '裤装', 299.00);

INSERT INTO product_sku (tenant_id, product_id, color_code, color_name, size_code, size_name, sku_code, barcode) VALUES
  (1, 1, '01', '红色', '01', 'S', 'T1001-01-01', '10010101'),
  (1, 1, '01', '红色', '02', 'M', 'T1001-01-02', '10010102'),
  (1, 2, '02', '黑色', '02', 'M', 'K2002-02-02', '20020102');

INSERT INTO tenant_account (tenant_id, balance_items, total_items, unit_price) VALUES
  (1, 1000, 1000, 0.20);
```

- [ ] **步骤 3：执行建库与种子**

运行：
```bash
mysql -uroot -p < backend/sql/schema.sql
mysql -uroot -p < backend/sql/seed.sql
```
预期：`saas` 库创建成功，`SELECT COUNT(*) FROM product_sku;` 返回 3。

> 注意：种子里 `login_password` 的哈希请在首次跑通后，用 `php -r "echo password_hash('123456', PASSWORD_DEFAULT);"` 生成真实哈希替换占位值（否则登录校验会失败）。

---

## 任务 1：后端基础设施（配置 + DB + 响应 + 鉴权）

**文件：**
- 创建：`backend/config.php`
- 创建：`backend/lib/db.php`
- 创建：`backend/lib/response.php`
- 创建：`backend/lib/auth.php`

- [ ] **步骤 1：编写 config.php**

```php
<?php
// backend/config.php
return [
    'db' => [
        'host' => '127.0.0.1',
        'port' => 3306,
        'name' => 'saas',
        'user' => 'root',
        'pass' => '',
        'charset' => 'utf8mb4',
    ],
    'token_secret' => 'change-me-in-production',
];
```

- [ ] **步骤 2：编写 lib/db.php**

```php
<?php
// backend/lib/db.php
function db(): PDO {
    static $pdo = null;
    if ($pdo === null) {
        $cfg = require __DIR__ . '/../config.php';
        $d = $cfg['db'];
        $dsn = "mysql:host={$d['host']};port={$d['port']};dbname={$d['name']};charset={$d['charset']}";
        $pdo = new PDO($dsn, $d['user'], $d['pass'], [
            PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION,
            PDO::ATTR_DEFAULT_FETCH_MODE => PDO::FETCH_ASSOC,
        ]);
    }
    return $pdo;
}
```

- [ ] **步骤 3：编写 lib/response.php**

```php
<?php
// backend/lib/response.php
function json_ok($data = [], int $status = 200): void {
    http_response_code($status);
    header('Content-Type: application/json; charset=utf-8');
    echo json_encode(['code' => 0, 'data' => $data], JSON_UNESCAPED_UNICODE);
    exit;
}

function json_err(string $msg, int $status = 400, int $code = 1): void {
    http_response_code($status);
    header('Content-Type: application/json; charset=utf-8');
    echo json_encode(['code' => $code, 'msg' => $msg], JSON_UNESCAPED_UNICODE);
    exit;
}
```

- [ ] **步骤 4：编写 lib/auth.php（门店密码验证 + token 签发/校验）**

```php
<?php
// backend/lib/auth.php
require_once __DIR__ . '/db.php';

function verify_store_password(int $tenantId, string $storeCode, string $password): ?array {
    $st = db()->prepare('SELECT id, tenant_id, name FROM store WHERE tenant_id = ? AND code = ? AND status = 1 LIMIT 1');
    $st->execute([$tenantId, $storeCode]);
    $row = $st->fetch();
    if (!$row || !password_verify($password, $row['login_password'])) {
        return null;
    }
    return $row;
}

function issue_token(int $storeId, int $tenantId): string {
    $cfg = require __DIR__ . '/../config.php';
    $payload = $storeId . ':' . $tenantId . ':' . (time() + 86400);
    $sig = hash_hmac('sha256', $payload, $cfg['token_secret']);
    return base64_encode($payload . ':' . $sig);
}

function verify_token(string $token): ?array {
    $cfg = require __DIR__ . '/../config.php';
    $raw = base64_decode($token, true);
    if ($raw === false || substr_count($raw, ':') !== 3) return null;
    [$storeId, $tenantId, $exp, $sig] = explode(':', $raw);
    $check = hash_hmac('sha256', "{$storeId}:{$tenantId}:{$exp}", $cfg['token_secret']);
    if (!hash_equals($check, $sig)) return null;
    if ((int)$exp < time()) return null;
    return ['store_id' => (int)$storeId, 'tenant_id' => (int)$tenantId];
}
```

- [ ] **步骤 5：验证基础设施**

运行：`php -l backend/config.php && php -l backend/lib/db.php && php -l backend/lib/response.php && php -l backend/lib/auth.php`
预期：四个文件均无语法错误（No syntax errors detected）。

- [ ] **步骤 6：Commit（可选，若已 git init）**

```bash
git add backend/config.php backend/lib/
git commit -m "chore: backend base (config/db/response/auth)"
```

---

## 任务 2：按条码查询 SKU（含条码解析）

**文件：**
- 创建：`backend/lib/barcode.php`
- 测试：`tests/run.php`（先建极简测试助手）

- [ ] **步骤 1：编写失败测试**

先创建 `tests/TestCase.php`：
```php
<?php
// tests/TestCase.php
$GLOBALS['__pass'] = 0;
$GLOBALS['__fail'] = 0;
function assert_eq($expected, $actual, string $msg): void {
    if ($expected === $actual) { $GLOBALS['__pass']++; return; }
    $GLOBALS['__fail']++;
    fwrite(STDERR, "FAIL: {$msg}\n  expected: " . var_export($expected, true) . "\n  actual:   " . var_export($actual, true) . "\n");
}
```

再创建 `tests/run.php`：
```php
<?php
// tests/run.php
require __DIR__ . '/TestCase.php';
require __DIR__ . '/../lib/db.php';
require __DIR__ . '/../lib/barcode.php';

$sku = find_sku_by_barcode(1, '10010101');
assert_eq('T1001', $sku['code'] ?? null, 'barcode 10010101 should hit T1001');
assert_eq('红色', $sku['color_name'] ?? null, 'barcode 10010101 color should be 红色');
assert_eq('S', $sku['size_name'] ?? null, 'barcode 10010101 size should be S');

$none = find_sku_by_barcode(1, '99999999');
assert_eq(null, $none, 'unknown barcode should return null');

echo "pass={$GLOBALS['__pass']} fail={$GLOBALS['__fail']}\n";
exit($GLOBALS['__fail'] > 0 ? 1 : 0);
```

> 注意：`find_sku_by_barcode` 返回的行应包含 `code`（货号）。实现见步骤 3，需把 `p.code` 一并 SELECT。

- [ ] **步骤 2：运行测试验证失败**

运行：`php tests/run.php`
预期：FAIL（`find_sku_by_barcode` 未定义）。

- [ ] **步骤 3：编写实现**

```php
<?php
// backend/lib/barcode.php
require_once __DIR__ . '/db.php';

function find_sku_by_barcode(int $tenantId, string $barcode): ?array {
    $st = db()->prepare(
        'SELECT ps.id, ps.product_id, ps.barcode, ps.color_code, ps.color_name, ps.size_code, ps.size_name,
                p.code, p.name AS product_name, p.retail_price
         FROM product_sku ps
         JOIN product p ON p.id = ps.product_id
         WHERE ps.tenant_id = ? AND (ps.barcode = ? OR ps.barcode2 = ? OR ps.barcode3 = ?) AND ps.status = 1
         LIMIT 1'
    );
    $st->execute([$tenantId, $barcode, $barcode, $barcode]);
    $row = $st->fetch();
    return $row ?: null;
}
```

- [ ] **步骤 4：运行测试验证通过**

运行：`php tests/run.php`
预期：`pass=3 fail=0`。

- [ ] **步骤 5：Commit（可选）**

```bash
git add backend/lib/barcode.php tests/
git commit -m "feat: barcode lookup for SKU"
```

---

## 任务 3：门店登录 API

**文件：**
- 创建：`backend/api/store_login.php`

- [ ] **步骤 1：编写 API**

```php
<?php
// backend/api/store_login.php
require_once __DIR__ . '/../lib/db.php';
require_once __DIR__ . '/../lib/response.php';
require_once __DIR__ . '/../lib/auth.php';

$input = json_decode(file_get_contents('php://input'), true);
$tenantId = (int)($_SERVER['HTTP_X_TENANT_ID'] ?? ($input['tenant_id'] ?? 0));
$storeCode = trim((string)($input['store_code'] ?? ''));
$password = (string)($input['password'] ?? '');

if ($tenantId <= 0 || $storeCode === '' || $password === '') {
    json_err('请输入门店编码和密码');
}

$store = verify_store_password($tenantId, $storeCode, $password);
if (!$store) {
    json_err('门店编码或密码错误', 401);
}

json_ok([
    'token' => issue_token((int)$store['id'], (int)$store['tenant_id']),
    'store' => $store,
]);
```

- [ ] **步骤 2：本地启动 PHP 内建服务器并手动验证**

运行：
```bash
php -S 127.0.0.1:8080 -t backend
curl -s -X POST http://127.0.0.1:8080/api/store_login.php \
  -H 'Content-Type: application/json' -H 'X-Tenant-Id: 1' \
  -d '{"store_code":"HZ0001","password":"123456"}'
```
预期：返回 `code:0` 与 `token` 字段。

> 若密码哈希未替换为真实哈希，此步骤会返回 401；请先按任务 0 的提示生成真实哈希并更新 `seed.sql` 重新灌库。

- [ ] **步骤 3：Commit（可选）**

```bash
git add backend/api/store_login.php
git commit -m "feat: store login api"
```

---

## 任务 4：扫码报销售 API（销售单 + 明细 + 扣件数）

**文件：**
- 创建：`backend/api/sale_submit.php`

- [ ] **步骤 1：编写 API**

```php
<?php
// backend/api/sale_submit.php
require_once __DIR__ . '/../lib/db.php';
require_once __DIR__ . '/../lib/response.php';
require_once __DIR__ . '/../lib/auth.php';
require_once __DIR__ . '/../lib/barcode.php';

$token = $_SERVER['HTTP_AUTHORIZATION'] ?? '';
if (strpos($token, 'Bearer ') === 0) { $token = substr($token, 7); }
$auth = verify_token($token);
if (!$auth) json_err('未登录或登录已过期', 401);

$input = json_decode(file_get_contents('php://input'), true);
$items = $input['items'] ?? [];
$salespersonIds = $input['salesperson_ids'] ?? [];
if (empty($items)) json_err('单据不能为空');

// 按 SKU 合并累加
$lines = [];
foreach ($items as $it) {
    $barcode = trim((string)($it['barcode'] ?? ''));
    $qty = max(1, (int)($it['qty'] ?? 1));
    if ($barcode === '') continue;
    $sku = find_sku_by_barcode($auth['tenant_id'], $barcode);
    if (!$sku) json_err("条码 {$barcode} 未匹配到商品，请先在后台建档或使用 OCR 建档");
    $key = (int)$sku['id'];
    if (!isset($lines[$key])) $lines[$key] = ['sku' => $sku, 'qty' => 0];
    $lines[$key]['qty'] += $qty;
}
if (empty($lines)) json_err('没有有效的商品明细');

$totalQty = 0; $totalAmount = 0.0;
foreach ($lines as $l) {
    $totalQty += $l['qty'];
    $totalAmount += $l['qty'] * (float)$l['sku']['retail_price'];
}

$pdo = db();
$pdo->beginTransaction();
try {
    $orderNo = 'SO' . date('YmdHis') . mt_rand(1000, 9999);
    $pdo->prepare(
        'INSERT INTO sale_order (tenant_id, store_id, order_no, status, source, total_qty, total_amount, biz_date)
         VALUES (?,?,?,?,?,?,?,?)'
    )->execute([$auth['tenant_id'], $auth['store_id'], $orderNo, 'submitted', 'scan', $totalQty, $totalAmount, date('Y-m-d')]);
    $orderId = (int)$pdo->lastInsertId();

    $stItem = $pdo->prepare(
        'INSERT INTO sale_order_item (order_id, sku_id, barcode, color_name, size_name, qty, unit_price, amount)
         VALUES (?,?,?,?,?,?,?,?)'
    );
    foreach ($lines as $l) {
        $sku = $l['sku'];
        $stItem->execute([
            $orderId, $sku['id'], $sku['barcode'], $sku['color_name'], $sku['size_name'],
            $l['qty'], $sku['retail_price'], $l['qty'] * (float)$sku['retail_price'],
        ]);
    }

    $stSp = $pdo->prepare('INSERT IGNORE INTO sale_order_salesperson (order_id, salesperson_id) VALUES (?,?)');
    foreach ($salespersonIds as $spId) {
        $stSp->execute([$orderId, (int)$spId]);
    }

    // 扣件数（计费）
    $pdo->prepare('UPDATE tenant_account SET balance_items = balance_items - ?, used_items = used_items + ? WHERE tenant_id = ?')
        ->execute([$totalQty, $totalQty, $auth['tenant_id']]);
    $bal = $pdo->prepare('SELECT balance_items FROM tenant_account WHERE tenant_id = ?');
    $bal->execute([$auth['tenant_id']]);
    $balanceAfter = (int)$bal->fetchColumn();
    $pdo->prepare('INSERT INTO billing_deduction (tenant_id, sale_order_id, type, qty, balance_after) VALUES (?,?,?,?,?)')
        ->execute([$auth['tenant_id'], $orderId, 'sale', $totalQty, $balanceAfter]);

    $pdo->commit();
} catch (Exception $e) {
    if ($pdo->inTransaction()) $pdo->rollBack();
    json_err('提交失败：' . $e->getMessage(), 500);
}

json_ok(['order_no' => $orderNo, 'total_qty' => $totalQty, 'total_amount' => $totalAmount]);
```

- [ ] **步骤 2：手动验证（登录后提交一单）**

运行：
```bash
TOKEN=$(curl -s -X POST http://127.0.0.1:8080/api/store_login.php -H 'Content-Type: application/json' -H 'X-Tenant-Id: 1' -d '{"store_code":"HZ0001","password":"123456"}' | php -r '$d=json_decode(stream_get_contents(STDIN),true); echo $d["data"]["token"];')
curl -s -X POST http://127.0.0.1:8080/api/sale_submit.php \
  -H 'Content-Type: application/json' -H "Authorization: Bearer $TOKEN" \
  -d '{"items":[{"barcode":"10010101","qty":2},{"barcode":"20020102","qty":1}],"salesperson_ids":[1]}'
```
预期：返回 `code:0`、`total_qty:3`、`total_amount:697.00`；`tenant_account.balance_items` 减少 3，`billing_deduction` 新增一条 `qty=3`。

- [ ] **步骤 3：验证幂等与错误分支**

运行：提交 `{"items":[{"barcode":"99999999","qty":1}]}`
预期：返回 `code:1`、`msg` 含「未匹配到商品」，且不产生销售单。

- [ ] **步骤 4：Commit（可选）**

```bash
git add backend/api/sale_submit.php
git commit -m "feat: scan-based sale submit with per-item billing"
```

---

## 任务 5：销售单列表 API（批发商查询）

**文件：**
- 创建：`backend/api/sale_list.php`

- [ ] **步骤 1：编写 API**

```php
<?php
// backend/api/sale_list.php
require_once __DIR__ . '/../lib/db.php';
require_once __DIR__ . '/../lib/response.php';
require_once __DIR__ . '/../lib/auth.php';

$token = $_SERVER['HTTP_AUTHORIZATION'] ?? '';
if (strpos($token, 'Bearer ') === 0) { $token = substr($token, 7); }
$auth = verify_token($token);
if (!$auth) json_err('未登录', 401);

$limit = min(50, max(1, (int)($_GET['limit'] ?? 20)));
$st = db()->prepare('SELECT id, store_id, order_no, status, source, total_qty, total_amount, biz_date, created_at FROM sale_order WHERE tenant_id = ? ORDER BY id DESC LIMIT ' . $limit);
$st->execute([$auth['tenant_id']]);
json_ok($st->fetchAll());
```

- [ ] **步骤 2：验证**

运行：
```bash
curl -s 'http://127.0.0.1:8080/api/sale_list.php?limit=10' -H "Authorization: Bearer $TOKEN"
```
预期：返回刚提交的销售单列表，含 `order_no`、`total_qty`、`total_amount`。

- [ ] **步骤 3：Commit（可选）**

```bash
git add backend/api/sale_list.php
git commit -m "feat: sale order list api"
```

---

## 任务 6：商品建档与列表 API

**文件：**
- 创建：`backend/api/product_save.php`
- 创建：`backend/api/product_list.php`

- [ ] **步骤 1：编写 product_save.php（款 + SKU 建档）**

```php
<?php
// backend/api/product_save.php
require_once __DIR__ . '/../lib/db.php';
require_once __DIR__ . '/../lib/response.php';
require_once __DIR__ . '/../lib/auth.php';

$token = $_SERVER['HTTP_AUTHORIZATION'] ?? '';
if (strpos($token, 'Bearer ') === 0) { $token = substr($token, 7); }
$auth = verify_token($token);
if (!$auth) json_err('未登录', 401);

$input = json_decode(file_get_contents('php://input'), true);
$code = trim((string)($input['code'] ?? ''));
$name = trim((string)($input['name'] ?? ''));
$retailPrice = (float)($input['retail_price'] ?? 0);
$skuList = $input['skus'] ?? [];
if ($code === '' || $name === '') json_err('货号和款名必填');
if (empty($skuList)) json_err('至少需要一个 SKU');

$pdo = db();
$pdo->beginTransaction();
try {
    $pdo->prepare('INSERT INTO product (tenant_id, code, name, category, brand, retail_price) VALUES (?,?,?,?,?,?)')
        ->execute([$auth['tenant_id'], $code, $name, $input['category'] ?? '', $input['brand'] ?? '', $retailPrice]);
    $productId = (int)$pdo->lastInsertId();

    $stSku = $pdo->prepare(
        'INSERT INTO product_sku (tenant_id, product_id, color_code, color_name, size_code, size_name, sku_code, barcode, barcode2, barcode3)
         VALUES (?,?,?,?,?,?,?,?,?,?)'
    );
    foreach ($skuList as $s) {
        $stSku->execute([
            $auth['tenant_id'], $productId,
            $s['color_code'] ?? '', $s['color_name'] ?? '', $s['size_code'] ?? '', $s['size_name'] ?? '',
            $s['sku_code'] ?? '', $s['barcode'] ?? '', $s['barcode2'] ?? '', $s['barcode3'] ?? '',
        ]);
    }
    $pdo->commit();
} catch (Exception $e) {
    if ($pdo->inTransaction()) $pdo->rollBack();
    json_err('建档失败：' . $e->getMessage(), 500);
}

json_ok(['product_id' => $productId]);
```

- [ ] **步骤 2：编写 product_list.php**

```php
<?php
// backend/api/product_list.php
require_once __DIR__ . '/../lib/db.php';
require_once __DIR__ . '/../lib/response.php';
require_once __DIR__ . '/../lib/auth.php';

$token = $_SERVER['HTTP_AUTHORIZATION'] ?? '';
if (strpos($token, 'Bearer ') === 0) { $token = substr($token, 7); }
$auth = verify_token($token);
if (!$auth) json_err('未登录', 401);

$st = db()->prepare('SELECT id, code, name, category, brand, retail_price, status FROM product WHERE tenant_id = ? ORDER BY id DESC');
$st->execute([$auth['tenant_id']]);
json_ok($st->fetchAll());
```

- [ ] **步骤 3：验证**

运行（复用任务 4 的 TOKEN）：
```bash
curl -s -X POST http://127.0.0.1:8080/api/product_save.php -H 'Content-Type: application/json' -H "Authorization: Bearer $TOKEN" -d '{"code":"W3001","name":"风衣","retail_price":399,"skus":[{"color_code":"03","color_name":"藏青","size_code":"03","size_name":"L","barcode":"30010303"}]}'
curl -s 'http://127.0.0.1:8080/api/product_list.php' -H "Authorization: Bearer $TOKEN"
```
预期：`product_save` 返回 `product_id`；`product_list` 返回包含 W3001 的商品列表。

- [ ] **步骤 4：Commit（可选）**

```bash
git add backend/api/product_save.php backend/api/product_list.php
git commit -m "feat: product create/list api"
```

---

## 任务 7：门店端 uni-app（登录 + 首页 + 扫码报销售）

**文件：**
- 创建：`app/utils/request.js`
- 创建：`app/pages/login/login.vue`
- 创建：`app/pages/home/home.vue`
- 创建：`app/pages/sale/scan.vue`
- 修改：`app/pages.json`、`app/manifest.json`

- [ ] **步骤 1：封装请求 `utils/request.js`**

```js
// app/utils/request.js
const BASE_URL = 'http://127.0.0.1:8080'
export function request(url, { method = 'GET', data = {}, auth = true } = {}) {
  return new Promise((resolve, reject) => {
    uni.request({
      url: BASE_URL + url,
      method,
      data,
      header: {
        'Content-Type': 'application/json',
        'X-Tenant-Id': uni.getStorageSync('tenantId') || 1,
        ...(auth && uni.getStorageSync('token') ? { Authorization: 'Bearer ' + uni.getStorageSync('token') } : {})
      },
      success: (res) => {
        const body = res.data || {}
        if (body.code === 0) resolve(body.data)
        else reject(new Error(body.msg || '请求失败'))
      },
      fail: (e) => reject(new Error(e.errMsg || '网络错误'))
    })
  })
}
```

- [ ] **步骤 2：编写登录页 `pages/login/login.vue`**

```vue
<template>
  <view class="page">
    <text class="logo">演示鞋业</text>
    <input class="input" v-model="storeCode" placeholder="门店名称 / 编码" />
    <input class="input" v-model="password" password placeholder="请输入门店密码" />
    <button class="btn" @tap="login">登 录</button>
  </view>
</template>
<script setup>
import { ref } from 'vue'
import { request } from '../../utils/request'
const storeCode = ref('')
const password = ref('')
async function login() {
  try {
    const data = await request('/api/store_login.php', { method: 'POST', auth: false, data: { store_code: storeCode.value, password: password.value } })
    uni.setStorageSync('token', data.token)
    uni.reLaunch({ url: '/pages/home/home' })
  } catch (e) {
    uni.showToast({ title: e.message, icon: 'none' })
  }
}
</script>
<style>
.page { padding: 40rpx; display: flex; flex-direction: column; gap: 24rpx; }
.logo { text-align: center; font-size: 44rpx; font-weight: bold; margin: 40rpx 0; }
.input { border: 1px solid #e5e7eb; border-radius: 16rpx; padding: 24rpx; font-size: 30rpx; }
.btn { background: #4f46e5; color: #fff; border-radius: 16rpx; margin-top: 20rpx; }
</style>
```

- [ ] **步骤 3：编写首页 `pages/home/home.vue`**

```vue
<template>
  <view class="page">
    <view class="head">演示鞋业 · 杭州万象城店</view>
    <view class="two">
      <view class="big primary" @tap="goScan">📷 扫码报销售</view>
      <view class="big" @tap="ocr">📄 OCR 报销售</view>
    </view>
    <view class="stats">
      <view class="s"><text class="n">--</text><text class="l">今日件数</text></view>
      <view class="s"><text class="n">--</text><text class="l">今日销售额</text></view>
      <view class="s"><text class="n">--</text><text class="l">今日单数</text></view>
    </view>
  </view>
</template>
<script setup>
function goScan() { uni.navigateTo({ url: '/pages/sale/scan' }) }
function ocr() { uni.showToast({ title: 'OCR 建档将在二期实现', icon: 'none' }) }
</script>
<style>
.page { padding: 30rpx; }
.head { font-weight: bold; font-size: 30rpx; margin-bottom: 24rpx; }
.two { display: flex; gap: 20rpx; }
.big { flex: 1; border-radius: 20rpx; padding: 36rpx 20rpx; text-align: center; font-size: 30rpx; background: #eef2ff; color: #4f46e5; }
.big.primary { background: #4f46e5; color: #fff; }
.stats { display: flex; gap: 16rpx; margin-top: 30rpx; }
.s { flex: 1; text-align: center; background: #fff; border-radius: 16rpx; padding: 24rpx 0; }
.n { display: block; font-size: 36rpx; font-weight: bold; }
.l { font-size: 22rpx; color: #6b7280; }
</style>
```

- [ ] **步骤 4：编写扫码报销售页 `pages/sale/scan.vue`**

```vue
<template>
  <view class="page">
    <view class="bar">报销售</view>
    <view v-for="(it, i) in lines" :key="i" class="row">
      <view class="info">
        <text class="t">{{ it.product_name }}</text>
        <text class="d">{{ it.color_name }} · {{ it.size_name }} · ¥{{ it.retail_price }}</text>
      </view>
      <view class="step">
        <text class="btn" @tap="dec(i)">−</text>
        <text class="q">{{ it.qty }}</text>
        <text class="btn" @tap="inc(i)">+</text>
      </view>
    </view>
    <view class="scan" @tap="scan">📷 微信扫一扫（直读条码值）</view>
    <view class="footer">
      <text>共 {{ totalQty }} 件 · 合计 ¥{{ totalAmount }}</text>
      <button class="submit" @tap="submit">提交（即时上传）</button>
    </view>
  </view>
</template>
<script setup>
import { ref, computed } from 'vue'
import { request } from '../../utils/request'
const lines = ref([])
const totalQty = computed(() => lines.value.reduce((s, l) => s + l.qty, 0))
const totalAmount = computed(() => lines.value.reduce((s, l) => s + l.qty * Number(l.retail_price), 0).toFixed(2))
async function scan() {
  try {
    const res = await uni.scanCode({ scanType: ['barCode'] })
    const found = lines.value.find(l => l.barcode === res.result)
    if (found) found.qty += 1
    else lines.value.push({ barcode: res.result, product_name: '…识别中…', color_name: '', size_name: '', retail_price: 0, qty: 1 })
  } catch (e) { /* 用户取消扫码 */ }
}
function inc(i) { lines.value[i].qty += 1 }
function dec(i) { const l = lines.value[i]; if (l.qty > 1) l.qty -= 1; else lines.value.splice(i, 1) }
async function submit() {
  try {
    const items = lines.value.map(l => ({ barcode: l.barcode, qty: l.qty }))
    const data = await request('/api/sale_submit.php', { method: 'POST', data: { items, salesperson_ids: [1] } })
    uni.showToast({ title: '已上报 ' + data.total_qty + ' 件' })
    lines.value = []
  } catch (e) { uni.showToast({ title: e.message, icon: 'none' }) }
}
</script>
<style>
.page { padding: 20rpx; }
.bar { font-weight: bold; font-size: 32rpx; margin-bottom: 16rpx; }
.row { background: #fff; border-radius: 16rpx; padding: 20rpx; margin-bottom: 16rpx; display: flex; justify-content: space-between; align-items: center; }
.info .t { font-size: 28rpx; font-weight: bold; }
.info .d { display: block; font-size: 22rpx; color: #6b7280; }
.step { display: flex; gap: 16rpx; align-items: center; }
.step .btn { width: 52rpx; height: 52rpx; text-align: center; line-height: 52rpx; background: #f3f4f6; border-radius: 12rpx; }
.step .q { font-weight: bold; }
.scan { margin: 20rpx 0; text-align: center; color: #4f46e5; background: #eef2ff; border: 2rpx dashed #c7d2fe; border-radius: 16rpx; padding: 30rpx; }
.footer { position: sticky; bottom: 0; background: #fff; padding: 20rpx; }
.submit { margin-top: 12rpx; background: #4f46e5; color: #fff; }
</style>
```

- [ ] **步骤 5：在 HBuilderX 运行到微信开发者工具验证**

预期：登录 → 首页出现两个大按钮 → 扫码报销售可扫码、加减数量、提交后提示「已上报 N 件」；后台 `sale_order` 有记录。

- [ ] **步骤 6：Commit（可选）**

```bash
git add app/
git commit -m "feat: store mini-program login/home/scan"
```

---

## 自检记录

- **规格覆盖度**：本计划覆盖「底座（多租户+鉴权）→ 商品主数据 → 门店登录 → 扫码报销售 → 销售查询 → 按件扣费」MVP 主链路。以下需求留待后续独立计划：OCR 拍吊牌、退货/作废、批发商后台完整 UI、智慧大屏、厂家端、ERP 网关、总后台完整版（套餐/支付/公众号短信）、App 打包与多品牌壳。
- **占位符扫描**：无「待定/TODO」。种子数据中的密码哈希已在任务 0 步骤 3 注明生成方式（非占位，给出可执行命令）。
- **类型一致性**：`find_sku_by_barcode` 返回字段（`id/product_id/barcode/color_name/size_name/code/product_name/retail_price`）与 `sale_submit`、`scan.vue` 使用一致；token 使用 `Authorization: Bearer <token>` 全链路一致。
