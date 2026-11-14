<?php
/**
 * 博翔零售快速报销售系统
 * 文件：sale_return_submit.php
 * 博翔软件 · 2026
 *
 * 退货 / 作废：部分退或整单作废，退回件数额度（金额2位四舍五入）。
 */
require_once __DIR__ . '/../lib/cors.php';
apply_cors();
require_once __DIR__ . '/../lib/db.php';
require_once __DIR__ . '/../lib/response.php';
require_once __DIR__ . '/../lib/auth.php';
require_once __DIR__ . '/../lib/erp.php';

$token = $_SERVER['HTTP_AUTHORIZATION'] ?? '';
if (strpos($token, 'Bearer ') === 0) { $token = substr($token, 7); }
$auth = verify_token($token);
if (!$auth || $auth['aud'] !== 'store') {
    json_err('未登录', 401);
}

$input = json_decode(file_get_contents('php://input'), true);
$requestId = trim((string)($input['request_id'] ?? ''));
$orderId = (int)($input['order_id'] ?? 0);
$type = ($input['type'] ?? 'partial') === 'void' ? 'void' : 'partial';
$reason = trim((string)($input['reason'] ?? ''));
$items = $input['items'] ?? [];
if ($requestId === '' || $orderId <= 0) {
    json_err('缺少 request_id 或 order_id');
}

// 幂等
$st = db()->prepare('SELECT id, return_no, total_qty, total_amount FROM sale_return WHERE tenant_id = ? AND request_id = ? LIMIT 1');
$st->execute([$auth['tenant_id'], $requestId]);
if ($existing = $st->fetch()) {
    json_ok($existing);
}

// 订单归属校验
$st = db()->prepare('SELECT id, status FROM sale_order WHERE id = ? AND tenant_id = ? AND store_id = ?');
$st->execute([$orderId, $auth['tenant_id'], $auth['store_id']]);
$order = $st->fetch();
if (!$order) {
    json_err('订单不存在', 404);
}
if (!in_array($order['status'], ['submitted', 'partial_return'], true)) {
    json_err('该订单不可退货');
}

$st = db()->prepare('SELECT id, sku_id, barcode, qty, unit_price FROM sale_order_item WHERE order_id = ?');
$st->execute([$orderId]);
$orderItems = $st->fetchAll();

$st = db()->prepare('SELECT ri.order_item_id, SUM(ri.qty) AS qty FROM sale_return_item ri JOIN sale_return r ON r.id = ri.return_id WHERE r.order_id = ? GROUP BY ri.order_item_id');
$st->execute([$orderId]);
$returned = [];
foreach ($st->fetchAll() as $r) {
    $returned[(int)$r['order_item_id']] = (int)$r['qty'];
}

$returnLines = [];
foreach ($orderItems as $oi) {
    $iid = (int)$oi['id'];
    $already = $returned[$iid] ?? 0;
    $remain = (int)$oi['qty'] - $already;
    if ($remain <= 0) continue;

    $want = null;
    if ($type === 'void') {
        $want = $remain;
    } else {
        foreach ($items as $it) {
            if ((int)($it['order_item_id'] ?? 0) === $iid) {
                $want = (int)($it['qty'] ?? 0);
                break;
            }
        }
        if ($want === null || $want <= 0) continue;
        if ($want > $remain) {
            json_err('退货数量超过可退数量');
        }
    }
    $returnLines[] = ['item' => $oi, 'qty' => $want];
}

if (empty($returnLines)) {
    json_err('没有可退的商品');
}

$totalQty = 0;
$totalAmount = 0.0;
foreach ($returnLines as $rl) {
    $totalQty += $rl['qty'];
    $totalAmount += round($rl['qty'] * (float)$rl['item']['unit_price'], 2);
}

$pdo = db();
$pdo->beginTransaction();
try {
    $returnNo = 'RT' . date('YmdHis') . mt_rand(1000, 9999);
    $pdo->prepare('INSERT INTO sale_return (tenant_id, store_id, order_id, return_no, request_id, type, total_qty, total_amount, reason) VALUES (?,?,?,?,?,?,?,?,?)')
        ->execute([$auth['tenant_id'], $auth['store_id'], $orderId, $returnNo, $requestId, $type, $totalQty, $totalAmount, $reason]);
    $returnId = (int)$pdo->lastInsertId();

    $stItem = $pdo->prepare('INSERT INTO sale_return_item (return_id, order_item_id, sku_id, barcode, qty, amount) VALUES (?,?,?,?,?,?)');
    foreach ($returnLines as $rl) {
        $oi = $rl['item'];
        $stItem->execute([$returnId, (int)$oi['id'], (int)$oi['sku_id'], $oi['barcode'], $rl['qty'], round($rl['qty'] * (float)$oi['unit_price'], 2)]);
    }

    $newStatus = $type === 'void' ? 'void' : 'partial_return';
    $pdo->prepare('UPDATE sale_order SET status = ? WHERE id = ?')->execute([$newStatus, $orderId]);

    // 退回件数额度（负向流水）
    $pdo->prepare('UPDATE tenant_account SET balance_items = balance_items + ?, used_items = used_items - ? WHERE tenant_id = ?')
        ->execute([$totalQty, $totalQty, $auth['tenant_id']]);
    $bal = $pdo->prepare('SELECT balance_items FROM tenant_account WHERE tenant_id = ?');
    $bal->execute([$auth['tenant_id']]);
    $balanceAfter = (int)$bal->fetchColumn();
    $pdo->prepare('INSERT INTO billing_deduction (tenant_id, sale_order_id, type, qty, balance_after) VALUES (?,?,?,?,?)')
        ->execute([$auth['tenant_id'], $orderId, 'return', -$totalQty, $balanceAfter]);

    $pdo->commit();
} catch (PDOException $e) {
    if ($pdo->inTransaction()) { $pdo->rollBack(); }
    if ((string)$e->getCode() === '23000') {
        $st = db()->prepare('SELECT id, return_no, total_qty, total_amount FROM sale_return WHERE tenant_id = ? AND request_id = ? LIMIT 1');
        $st->execute([$auth['tenant_id'], $requestId]);
        if ($existing = $st->fetch()) { json_ok($existing); }
    }
    json_err('退货失败：' . $e->getMessage(), 500);
}

erp_push_return_order($auth['tenant_id'], $returnId);
json_ok(['id' => $returnId, 'return_no' => $returnNo, 'total_qty' => $totalQty, 'total_amount' => $totalAmount]);

