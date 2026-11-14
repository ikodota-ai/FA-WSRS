<?php
/**
 * 博翔零售快速报销售系统
 * 文件：sale_list.php
 * 博翔软件 · 2026
 */
require_once __DIR__ . '/../lib/cors.php';
apply_cors();
// 销售单列表（store=本店；tenant=全租户）
require_once __DIR__ . '/../lib/db.php';
require_once __DIR__ . '/../lib/response.php';
require_once __DIR__ . '/../lib/auth.php';

$token = $_SERVER['HTTP_AUTHORIZATION'] ?? '';
if (strpos($token, 'Bearer ') === 0) {
    $token = substr($token, 7);
}
$auth = verify_token($token);
if (!$auth) {
    json_err('未登录', 401);
}

$limit = min(50, max(1, (int)($_GET['limit'] ?? 20)));
if ($auth['aud'] === 'tenant') {
    $st = db()->prepare('SELECT id, store_id, order_no, status, source, total_qty, total_amount, biz_date, created_at FROM sale_order WHERE tenant_id = ? ORDER BY id DESC LIMIT ' . $limit);
    $st->execute([$auth['tenant_id']]);
} else {
    $st = db()->prepare('SELECT id, store_id, order_no, status, source, total_qty, total_amount, biz_date, created_at FROM sale_order WHERE tenant_id = ? AND store_id = ? ORDER BY id DESC LIMIT ' . $limit);
    $st->execute([$auth['tenant_id'], $auth['store_id']]);
}
json_ok($st->fetchAll());



