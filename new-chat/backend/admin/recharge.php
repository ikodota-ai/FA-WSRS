<?php
/**
 * 博翔零售快速报销售系统
 * 文件：recharge.php（批发商后台 · 在线充值）
 * 博翔软件 · 2026
 *
 * 商户有厂家(factory_id)时由厂家代付，本页只读展示；否则可微信扫码自助充值。
 */
require_once __DIR__ . '/inc/guard.php';
require_once __DIR__ . '/../lib/wxpay.php';
require_once __DIR__ . '/../lib/recharge.php';
$pageTitle = '在线充值 · 博翔零售';
$active = 'recharge';
$msg = ''; $msgType = '';
$pending = null;

// 支付结果轮询（AJAX）
if (isset($_GET['check'])) {
    header('Content-Type: application/json; charset=utf-8');
    $st = db()->prepare('SELECT status FROM billing_recharge WHERE order_no = ? AND tenant_id = ? LIMIT 1');
    $st->execute([$_GET['check'], $tenantId]);
    $row = $st->fetch();
    echo json_encode(['paid' => ($row && $row['status'] === 'paid')]);
    exit;
}

$st = db()->prepare('SELECT factory_id FROM tenant WHERE id = ?');
$st->execute([$tenantId]);
$hasFactory = (int)$st->fetchColumn() > 0;

$st = db()->prepare('SELECT balance_items, unit_price FROM tenant_account WHERE tenant_id = ?');
$st->execute([$tenantId]);
$acc = $st->fetch();

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    if ($hasFactory) { $msg = '本商户由厂家代付，无需自助充值'; $msgType = 'err'; }
    else {
        $planId = (int)($_POST['plan_id'] ?? 0);
        $st = db()->prepare('SELECT * FROM billing_plan WHERE id = ? AND status = 1');
        $st->execute([$planId]);
        $plan = $st->fetch();
        if (!$plan) { $msg = '请选择有效充值档位'; $msgType = 'err'; }
        else {
            try {
                $cfg = wxpay_config();
                if (empty($cfg['enabled'])) { throw new RuntimeException('微信支付未配置'); }
                $r = recharge_create($tenantId, null, $plan);
                $amountFen = (int)round($r['pay_amount'] * 100);
                $codeUrl = wxpay_native_create($r['order_no'], '报销售额度充值', $amountFen);
                $pending = ['order_no' => $r['order_no'], 'code_url' => $codeUrl, 'pay_amount' => $r['pay_amount'], 'credit_items' => $r['credit_items']];
            } catch (Exception $e) {
                $msg = '下单失败：' . $e->getMessage(); $msgType = 'err';
            }
        }
    }
}

$plans = db()->query('SELECT * FROM billing_plan WHERE status = 1 ORDER BY sort ASC, id ASC')->fetchAll();

include __DIR__ . '/inc/header.php';
?>
<h1>在线充值</h1>
<?php if ($msg): ?><div class="msg <?= $msgType ?>"><?= htmlspecialchars($msg) ?></div><?php endif; ?>

<?php if ($acc): ?>
<p style="font-size:15px; margin-bottom:14px;">当前剩余件数 <b><?= (int)$acc['balance_items'] ?></b> · 单价 <?= $acc['unit_price'] === null ? '默认' : '¥' . $acc['unit_price'] ?></p>
<?php endif; ?>

<?php if ($hasFactory): ?>
<div class="panel"><h2>由厂家代付</h2><p style="color:#6b7280;">本商户隶属于厂家，额度由厂家端统一充值，此处无需支付。</p></div>
<?php else: ?>
<?php if ($pending): ?>
<div class="panel">
  <h2>请使用微信扫码支付（¥<?= number_format($pending['pay_amount'], 2) ?>，到账 <?= (int)$pending['credit_items'] ?> 件）</h2>
  <img src="https://api.qrserver.com/v1/create-qr-code/?size=240x240&data=<?= urlencode($pending['code_url']) ?>" alt="微信支付二维码" style="width:240px;height:240px;">
  <p style="font-size:12px;color:#6b7280;">单号：<?= htmlspecialchars($pending['order_no']) ?> · 支付成功后本页自动刷新</p>
  <script>setInterval(function(){ fetch('recharge.php?check=<?= urlencode($pending['order_no']) ?>').then(function(r){return r.json();}).then(function(j){ if(j.paid) location.reload(); }); }, 3000);</script>
</div>
<?php else: ?>
<div class="panel">
  <h2>选择充值档位（买多少送多少）</h2>
  <div class="grid2">
  <?php foreach ($plans as $p): ?>
    <form method="post" class="field" style="border:1px solid #e5e7eb; border-radius:10px; padding:14px;">
      <?= csrf_field() ?>
      <input type="hidden" name="plan_id" value="<?= (int)$p['id'] ?>">
      <div style="font-weight:700; font-size:15px;"><?= htmlspecialchars($p['name']) ?></div>
      <div style="font-size:12px; color:#059669;">买 <?= (int)$p['buy_items'] ?> 件送 <?= (int)$p['gift_items'] ?> 件</div>
      <div style="font-size:12px; color:#6b7280; margin:6px 0;">实付 ¥<?= number_format((float)$p['pay_amount'], 2) ?></div>
      <button class="btn btn-p" type="submit">微信支付</button>
    </form>
  <?php endforeach; ?>
  </div>
  <?php if (empty($plans)): ?><p style="color:#9ca3af;">暂无可用档位</p><?php endif; ?>
</div>
<?php endif; ?>
<?php endif; ?>
<?php include __DIR__ . '/inc/footer.php'; ?>
