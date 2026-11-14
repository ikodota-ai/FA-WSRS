<?php
/**
 * 博翔零售快速报销售系统
 * 文件：sale_order_detail.php
 * 博翔软件 · 2026
 */
// 销售单详情（含明细与已退数量）
require_once __DIR__ . '/../lib/cors.php';
apply_cors();
require_once __DIR__ . '/../lib/db.php';
require_once __DIR__ . '/../lib/response.php';
require_once __DIR__ . '/../lib/auth.php';

$token = $_SERVER['HTTP_AUTHORIZATION'] ?? '';
if (strpos($token, 'Bearer ') === 0) { $token = substr($token, 7); }
$auth = verify_token($token);
if (!$auth) {
    json_err('未登录', 401);
}

$orderId = (int)($_GET['id'] ?? 0);
if ($orderId <= 0) {
    json_err('缺少订单 id');
}

if ($auth['aud'] === 'store') {
    $st = db()->prepare('SELECT id, order_no, status, source, total_qty, total_amount, biz_date, created_at FROM sale_order WHERE id = ? AND tenant_id = ? AND store_id = ?');
    $st->execute([$orderId, $auth['tenant_id'], $auth['store_id']]);
} else {
    $st = db()->prepare('SELECT id, order_no, status, source, total_qty, total_amount, biz_date, created_at FROM sale_order WHERE id = ? AND tenant_id = ?');
    $st->execute([$orderId, $auth['tenant_id']]);
}
$order = $st->fetch();
if (!$order) {
    json_err('订单不存在', 404);
}

$st = db()->prepare('SELECT id, sku_id, barcode, color_name, size_name, qty, unit_price, amount FROM sale_order_item WHERE order_id = ?');
$st->execute([$orderId]);
$items = $st->fetchAll();

$st = db()->prepare('SELECT ri.order_item_id, SUM(ri.qty) AS qty FROM sale_return_item ri JOIN sale_return r ON r.id = ri.return_id WHERE r.order_id = ? GROUP BY ri.order_item_id');
$st->execute([$orderId]);
$returned = [];
foreach ($st->fetchAll() as $r) {
    $returned[(int)$r['order_item_id']] = (int)$r['qty'];
}

foreach ($items as &$it) {
    $rid = (int)$it['id'];
    $it['returned_qty'] = $returned[$rid] ?? 0;
    $it['returnable_qty'] = max(0, (int)$it['qty'] - $it['returned_qty']);
}
unset($it);

json_ok(['order' => $order, 'items' => $items]);


