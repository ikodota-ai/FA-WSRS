<?php
/**
 * 博翔零售快速报销售系统
 * 文件：accounts.php（平台运营端 · 账户流水 / 手动充值）
 * 博翔软件 · 2026
 */
require_once __DIR__ . '/inc/guard.php';
require_once __DIR__ . '/../lib/notify.php';
$pageTitle = '账户流水 · 博翔总后台';
$active = 'accounts';
$msg = ''; $msgType = '';

$tenants = db()->query('SELECT t.id, t.name FROM tenant t ORDER BY t.id')->fetchAll();
$tenantId = (int)($_GET['tenant_id'] ?? ($tenants[0]['id'] ?? 0));

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    platform_csrf_check();
    $tenantId = (int)($_POST['tenant_id'] ?? 0);
    $buy = max(0, (int)($_POST['buy_items'] ?? 0));
    $gift = max(0, (int)($_POST['gift_items'] ?? 0));
    $pay = (float)($_POST['pay_amount'] ?? 0);
    if ($tenantId <= 0 || $buy <= 0) { $msg = '请选择商户并填写购买件数'; $msgType = 'err'; }
    else {
        $credit = $buy + $gift;
        $pdo = db(); $pdo->beginTransaction();
        try {
            $orderNo = 'RC' . date('YmdHis') . mt_rand(1000, 9999);
            $pdo->prepare('INSERT INTO billing_recharge (tenant_id, order_no, type, pay_amount, buy_items, gift_items, credit_items, status, paid_at) VALUES (?,?,?,?,?,?,?,?,NOW())')
                ->execute([$tenantId, $orderNo, 'manual', $pay, $buy, $gift, $credit, 'paid']);
            $pdo->prepare('UPDATE tenant_account SET balance_items = balance_items + ?, total_items = total_items + ? WHERE tenant_id = ?')
                ->execute([$credit, $credit, $tenantId]);
            $pdo->commit();
            $msg = '已充值到账 ' . $credit . ' 件'; $msgType = 'ok';
            notify_send($tenantId, 'recharge', ['items' => $credit]);
        } catch (Exception $e) {
            if ($pdo->inTransaction()) $pdo->rollBack();
            $msg = '充值失败：' . $e->getMessage(); $msgType = 'err';
        }
    }
}

$acct = db()->prepare('SELECT balance_items, total_items, used_items, unit_price FROM tenant_account WHERE tenant_id = ?');
$acct->execute([$tenantId]);
$acc = $acct->fetch();
$recharges = db()->prepare('SELECT order_no, type, pay_amount, buy_items, gift_items, credit_items, created_at FROM billing_recharge WHERE tenant_id = ? ORDER BY id DESC LIMIT 30');
$recharges->execute([$tenantId]);
$recharges = $recharges->fetchAll();
$deductions = db()->prepare('SELECT type, qty, balance_after, created_at FROM billing_deduction WHERE tenant_id = ? ORDER BY id DESC LIMIT 30');
$deductions->execute([$tenantId]);
$deductions = $deductions->fetchAll();

include __DIR__ . '/inc/header.php';
?>
<h1>账户流水 / 手动充值</h1>
<?php if ($msg): ?><div class="msg <?= $msgType ?>"><?= htmlspecialchars($msg) ?></div><?php endif; ?>

<div class="panel">
  <h2>选择商户</h2>
  <form method="get" style="max-width:420px;">
    <div class="field"><select name="tenant_id" onchange="this.form.submit()">
      <?php foreach ($tenants as $t): ?><option value="<?= (int)$t['id'] ?>" <?= $tenantId === (int)$t['id'] ? 'selected' : '' ?>><?= htmlspecialchars($t['name']) ?></option><?php endforeach; ?>
    </select></div>
  </form>
  <?php if ($acc): ?>
  <p style="font-size:14px;">剩余件数 <b><?= (int)$acc['balance_items'] ?></b> · 累计到账 <b><?= (int)$acc['total_items'] ?></b> · 累计已用 <b><?= (int)$acc['used_items'] ?></b> · 单价 <?= $acc['unit_price'] === null ? '默认' : '¥' . $acc['unit_price'] ?></p>
  <?php endif; ?>
</div>

<div class="panel">
  <h2>手动充值（线下收款后加件数）</h2>
  <form method="post" class="form">
    <?= platform_csrf_field() ?>
    <input type="hidden" name="tenant_id" value="<?= (int)$tenantId ?>">
    <div class="grid2">
      <div class="field"><label>购买件数 *</label><input name="buy_items" type="number"></div>
      <div class="field"><label>赠送件数</label><input name="gift_items" type="number" value="0"></div>
      <div class="field"><label>实收金额（元）</label><input name="pay_amount" type="number" step="0.01"></div>
    </div>
    <button class="btn btn-p" type="submit">确认充值</button>
  </form>
</div>

<div class="panel">
  <h2>充值记录</h2>
  <table><tr><th>单号</th><th>实收</th><th>买</th><th>送</th><th>到账</th><th>时间</th></tr>
  <?php foreach ($recharges as $r): ?><tr><td><?= htmlspecialchars($r['order_no']) ?></td><td>¥<?= number_format((float)$r['pay_amount'],2) ?></td><td><?= (int)$r['buy_items'] ?></td><td><?= (int)$r['gift_items'] ?></td><td><?= (int)$r['credit_items'] ?></td><td><?= htmlspecialchars($r['created_at']) ?></td></tr><?php endforeach; ?>
  </table>
</div>

<div class="panel">
  <h2>扣费 / 退回记录</h2>
  <table><tr><th>类型</th><th>件数</th><th>变动后余额</th><th>时间</th></tr>
  <?php foreach ($deductions as $d): ?><tr><td><?= $d['type'] === 'sale' ? '销售扣费' : '退货退回' ?></td><td><?= (int)$d['qty'] ?></td><td><?= (int)$d['balance_after'] ?></td><td><?= htmlspecialchars($d['created_at']) ?></td></tr><?php endforeach; ?>
  </table>
</div>
<?php include __DIR__ . '/inc/footer.php'; ?>

