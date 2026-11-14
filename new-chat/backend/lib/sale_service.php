<?php
/**
 * 博翔零售快速报销售系统
 * 文件：sale_service.php
 * 博翔软件 · 2026
 *
 * 销售下单公共逻辑（扫码 / OCR 共用）：
 *   - request_id 幂等
 *   - 按 SKU 合并累加
 *   - 营业员归属校验；未指定时自动挂本店默认营业员
 *   - 金额按“分”精度四舍五入到 2 位小数
 *   - 建单 + 明细 + 按件扣费
 */
require_once __DIR__ . '/db.php';
require_once __DIR__ . '/barcode.php';

/** 按 request_id 查已有销售单（幂等） */
function find_sale_order_by_request(int $tenantId, string $requestId): ?array {
    $st = db()->prepare('SELECT id, order_no, total_qty, total_amount FROM sale_order WHERE tenant_id = ? AND request_id = ? LIMIT 1');
    $st->execute([$tenantId, $requestId]);
    $row = $st->fetch();
    return $row ?: null;
}

/** 主下单流程 */
function submit_sale_order(int $tenantId, int $storeId, string $requestId, array $items, array $salespersonIds, string $source): array {
    $existing = find_sale_order_by_request($tenantId, $requestId);
    if ($existing) {
        return $existing;
    }

    // 按 SKU 合并累加
    $lines = [];
    foreach ($items as $it) {
        $barcode = trim((string)($it['barcode'] ?? ''));
        $qty = (int)($it['qty'] ?? 1);
        if ($qty <= 0) {
            throw new RuntimeException('商品数量必须为正整数');
        }
        if ($barcode === '') {
            continue;
        }
        $sku = find_sku_by_barcode($tenantId, $barcode);
        if (!$sku) {
            throw new RuntimeException("条码 {$barcode} 未匹配到商品，请先建档");
        }
        $key = (int)$sku['id'];
        if (!isset($lines[$key])) {
            $lines[$key] = ['sku' => $sku, 'qty' => 0];
        }
        $lines[$key]['qty'] += $qty;
    }
    if (empty($lines)) {
        throw new RuntimeException('没有有效的商品明细');
    }

    // 营业员归属校验；未指定时自动取本店默认营业员
    $validSp = [];
    if (!empty($salespersonIds)) {
        $ids = array_values(array_unique(array_map('intval', $salespersonIds)));
        $in = implode(',', array_fill(0, count($ids), '?'));
        $st = db()->prepare("SELECT id FROM salesperson WHERE store_id = ? AND status = 1 AND id IN ({$in})");
        $st->execute(array_merge([$storeId], $ids));
        $validSp = $st->fetchAll(PDO::FETCH_COLUMN);
        if (count($validSp) !== count($ids)) {
            throw new RuntimeException('存在不属于本店的营业员');
        }
    } else {
        $st = db()->prepare('SELECT id FROM salesperson WHERE store_id = ? AND is_default = 1 AND status = 1 LIMIT 1');
        $st->execute([$storeId]);
        $def = $st->fetchColumn();
        if ($def) {
            $validSp = [(int)$def];
        }
    }

    $totalQty = 0;
    $totalAmount = 0.0;
    foreach ($lines as $l) {
        $totalQty += $l['qty'];
        $totalAmount += round($l['qty'] * (float)$l['sku']['retail_price'], 2);
    }

    // 计费账户校验
    $acct = db()->prepare('SELECT balance_items, overdraft_items, block_when_exceed FROM tenant_account WHERE tenant_id = ?');
    $acct->execute([$tenantId]);
    $acc = $acct->fetch();
    if (!$acc) {
        throw new RuntimeException('计费账户未初始化，请联系平台');
    }
    if ((int)$acc['block_when_exceed'] === 1 && ((int)$acc['balance_items'] - $totalQty) < -((int)$acc['overdraft_items'])) {
        throw new RuntimeException('余额不足，请先充值');
    }

    $pdo = db();
    $pdo->beginTransaction();
    try {
        $orderNo = 'SO' . date('YmdHis') . mt_rand(1000, 9999);
        $pdo->prepare('INSERT INTO sale_order (tenant_id, store_id, order_no, request_id, status, source, total_qty, total_amount, biz_date) VALUES (?,?,?,?,?,?,?,?,?)')
            ->execute([$tenantId, $storeId, $orderNo, $requestId, 'submitted', $source, $totalQty, $totalAmount, date('Y-m-d')]);
        $orderId = (int)$pdo->lastInsertId();

        $stItem = $pdo->prepare('INSERT INTO sale_order_item (order_id, sku_id, barcode, color_name, size_name, qty, unit_price, amount) VALUES (?,?,?,?,?,?,?,?)');
        foreach ($lines as $l) {
            $sku = $l['sku'];
            $stItem->execute([$orderId, (int)$sku['id'], $sku['barcode'], $sku['color_name'], $sku['size_name'], $l['qty'], $sku['retail_price'], round($l['qty'] * (float)$sku['retail_price'], 2)]);
        }

        $stSp = $pdo->prepare('INSERT INTO sale_order_salesperson (order_id, salesperson_id) VALUES (?,?)');
        foreach ($validSp as $spId) {
            $stSp->execute([$orderId, (int)$spId]);
        }

        // 按件扣费
        $pdo->prepare('UPDATE tenant_account SET balance_items = balance_items - ?, used_items = used_items + ? WHERE tenant_id = ?')
            ->execute([$totalQty, $totalQty, $tenantId]);
        $bal = $pdo->prepare('SELECT balance_items FROM tenant_account WHERE tenant_id = ?');
        $bal->execute([$tenantId]);
        $balanceAfter = (int)$bal->fetchColumn();
        $pdo->prepare('INSERT INTO billing_deduction (tenant_id, sale_order_id, type, qty, balance_after) VALUES (?,?,?,?,?)')
            ->execute([$tenantId, $orderId, 'sale', $totalQty, $balanceAfter]);

        $pdo->commit();
    } catch (PDOException $e) {
        if ($pdo->inTransaction()) {
            $pdo->rollBack();
        }
        if ((string)$e->getCode() === '23000') {
            $existing = find_sale_order_by_request($tenantId, $requestId);
            if ($existing) {
                return $existing;
            }
        }
        throw $e;
    }

    return ['id' => $orderId, 'order_no' => $orderNo, 'total_qty' => $totalQty, 'total_amount' => $totalAmount];
}
