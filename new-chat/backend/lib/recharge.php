<?php
/**
 * 博翔零售快速报销售系统
 * 文件：recharge.php
 * 博翔软件 · 2026
 *
 * 充值订单创建与到账处理（幂等）。
 * factoryId 非空表示厂家代付。
 */
require_once __DIR__ . '/db.php';
require_once __DIR__ . '/notify.php';

/** 创建待支付充值单 */
function recharge_create(int $tenantId, ?int $factoryId, array $plan): array {
    $buy = max(1, (int)($plan['buy_items'] ?? 0));
    $gift = max(0, (int)($plan['gift_items'] ?? 0));
    $pay = round((float)($plan['pay_amount'] ?? 0), 2);
    $credit = $buy + $gift;
    $orderNo = 'RC' . date('YmdHis') . mt_rand(1000, 9999);
    $pdo = db();
    $pdo->prepare('INSERT INTO billing_recharge (tenant_id, factory_id, order_no, type, pay_amount, buy_items, gift_items, credit_items, status) VALUES (?,?,?,?,?,?,?,?,?)')
        ->execute([$tenantId, $factoryId, $orderNo, 'wechat', $pay, $buy, $gift, $credit, 'pending']);
    return ['id' => (int)$pdo->lastInsertId(), 'order_no' => $orderNo, 'pay_amount' => $pay, 'credit_items' => $credit];
}

/** 支付回调到账（幂等） */
function recharge_mark_paid(string $orderNo, string $transactionId): void {
    $pdo = db();
    $st = $pdo->prepare('SELECT id, tenant_id, credit_items, status FROM billing_recharge WHERE order_no = ? LIMIT 1');
    $st->execute([$orderNo]);
    $r = $st->fetch();
    if (!$r) {
        throw new RuntimeException('充值单不存在');
    }
    if ($r['status'] === 'paid') {
        return; // 已处理，幂等
    }
    $pdo->beginTransaction();
    try {
        $st = $pdo->prepare("UPDATE billing_recharge SET status = 'paid', transaction_id = ?, paid_at = NOW() WHERE id = ? AND status = 'pending'");
        $st->execute([$transactionId, (int)$r['id']]);
        if ($st->rowCount() > 0) {
            $credit = (int)$r['credit_items'];
            $pdo->prepare('UPDATE tenant_account SET balance_items = balance_items + ?, total_items = total_items + ? WHERE tenant_id = ?')
                ->execute([$credit, $credit, (int)$r['tenant_id']]);
        }
        $pdo->commit();
    } catch (Exception $e) {
        if ($pdo->inTransaction()) { $pdo->rollBack(); }
        throw $e;
    }
    // 充值成功通知（尽力而为）
    notify_send((int)$r['tenant_id'], 'recharge', ['items' => (int)$r['credit_items']]);
}
