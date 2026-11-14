<?php
/**
 * 博翔零售快速报销售系统
 * 文件：store_login.php
 * 博翔软件 · 2026
 *
 * 门店登录：校验门店密码；连续失败 5 次锁定 15 分钟（防暴力破解）。
 */
require_once __DIR__ . '/../lib/cors.php';
apply_cors();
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

$st = db()->prepare('SELECT id, tenant_id, name, login_password, failed_attempts, locked_until FROM store WHERE tenant_id = ? AND code = ? AND status = 1 LIMIT 1');
$st->execute([$tenantId, $storeCode]);
$store = $st->fetch();
if (!$store) {
    json_err('门店编码或密码错误', 401);
}
if (!empty($store['locked_until']) && strtotime($store['locked_until']) > time()) {
    json_err('尝试次数过多，请 15 分钟后再试', 429);
}
if (!password_verify($password, $store['login_password'])) {
    $attempts = (int)$store['failed_attempts'] + 1;
    $lock = $attempts >= 5 ? date('Y-m-d H:i:s', time() + 900) : null;
    db()->prepare('UPDATE store SET failed_attempts = ?, locked_until = ? WHERE id = ?')->execute([$attempts, $lock, $store['id']]);
    json_err('门店编码或密码错误', 401);
}

// 登录成功：清零失败计数
db()->prepare('UPDATE store SET failed_attempts = 0, locked_until = NULL WHERE id = ?')->execute([$store['id']]);

json_ok([
    'token' => issue_store_token((int)$store['id'], (int)$store['tenant_id']),
    'store' => ['id' => (int)$store['id'], 'tenant_id' => (int)$store['tenant_id'], 'name' => $store['name']],
]);
