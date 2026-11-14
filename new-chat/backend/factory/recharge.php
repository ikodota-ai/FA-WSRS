<?php
/**
 * 博翔零售快速报销售系统
 * 文件：recharge.php（厂家端 · 代批发商充值）
 * 博翔软件 · 2026
 *
 * 厂家为名下批发商微信扫码充值。
 */
require_once __DIR__ . '/inc/guard.php';
require_once __DIR__ . '/../lib/wxpay.php';
require_once __DIR__ . '/../lib/recharge.php';
$pageTitle = '代商户充值 · 博翔厂家端';
$active = 'recharge';
$msg = ''; $msgType = '';
$pending = null;

if (isset($_GET['check'])) {
    header('Content-Type: application/json; charset=utf-8');
    $st = db()->prepare('SELECT r.status FROM billing_recharge r JOIN tenant t ON t.id = r.tenant_id WHERE r.order_no = ? AND t.factory_id = ? LIMIT 1');
    $st->execute([$_GET['check'], $factoryId]);
    $row = $st->fetch();
    echo json_encode(['paid' => ($row && $row['status'] === 'paid')]);
    exit;
}

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    factory_csrf_check();
    $tid = (int)($_POST['tenant_id'] ?? 0);
    $planId = (int)($_POST['plan_id'] ?? 0);
    $st = db()->prepare('SELECT id FROM tenant WHERE id = ? AND factory_id = ?');
    $st->execute([$tid, $factoryId]);
    if (!$st->fetch()) { $msg = '请选择名下批发商'; $msgType = 'err'; }
    else {
        $st = db()->prepare('SELECT * FROM billing_plan WHERE id = ? AND status = 1');
        $st->execute([$planId]);
        $plan = $st->fetch();
        if (!$plan) { $msg = '请选择有效档位'; $msgType = 'err'; }
        else {
            try {
                $cfg = wxpay_config();
                if (empty($cfg['enabled'])) { throw new RuntimeException('微信支付未配置'); }
                $r = recharge_create($tid, $factoryId, $plan);
                $codeUrl = wxpay_native_create($r['order_no'], '报销售额度充值', (int)round($r['pay_amount'] * 100));
                $pending = ['order_no' => $r['order_no'], 'code_url' => $codeUrl, 'pay_amount' => $r['pay_amount'], 'credit_items' => $r['credit_items']];
            } catch (Exception $e) {
                $msg = '下单失败：' . $e->getMessage(); $msgType = 'err';
            }
        }
    }
}

$tenants = db()->prepare('SELECT t.id, t.name, a.balance_items FROM tenant t LEFT JOIN tenant_account a ON a.tenant_id = t.id WHERE t.factory_id = ? ORDER BY t.id');
$tenants->execute([$factoryId]);
$tenants = $tenants->fetchAll();
$plans = db()->query('SELECT * FROM billing_plan WHERE status = 1 ORDER BY sort ASC, id ASC')->fetchAll();

include __DIR__ . '/inc/header.php';
?>
<h1>代商户充值</h1>
<?php if ($msg): ?><div class="msg <?= $msgType ?>"><?= htmlspecialchars($msg) ?></div><?php endif; ?>

<?php if ($pending): ?>
<div class="panel">
  <h2>请使用微信扫码支付（¥<?= number_format($pending['pay_amount'], 2) ?>，到账 <?= (int)$pending['credit_items'] ?> 件）</h2>
  <img src="https://api.qrserver.com/v1/create-qr-code/?size=240x240&data=<?= urlencode($pending['code_url']) ?>" alt="微信支付二维码" style="width:240px;height:240px;">
  <p style="font-size:12px;color:#6b7280;">单号：<?= htmlspecialchars($pending['order_no']) ?> · 支付成功后自动刷新</p>
  <script>setInterval(function(){ fetch('recharge.php?check=<?= urlencode($pending['order_no']) ?>').then(function(r){return r.json();}).then(function(j){ if(j.paid) location.reload(); }); }, 3000);</script>
</div>
<?php else: ?>
<div class="panel">
  <h2>选择批发商与档位</h2>
  <form method="post" style="max-width:640px;">
    <?= factory_csrf_field() ?>
    <div class="field"><label>批发商</label>
      <select name="tenant_id">
        <?php foreach ($tenants as $t): ?><option value="<?= (int)$t['id'] ?>"><?= htmlspecialchars($t['name']) ?>（剩余 <?= (int)$t['balance_items'] ?> 件）</option><?php endforeach; ?>
      </select>
    </div>
    <div class="field"><label>充值档位</label>
      <select name="plan_id">
        <?php foreach ($plans as $p): ?><option value="<?= (int)$p['id'] ?>"><?= htmlspecialchars($p['name']) ?> · 实付 ¥<?= number_format((float)$p['pay_amount'], 2) ?></option><?php endforeach; ?>
      </select>
    </div>
    <button class="btn btn-p" type="submit">微信支付</button>
  </form>
  <?php if (empty($tenants)): ?><p style="color:#9ca3af;">名下暂无批发商</p><?php endif; ?>
</div>
<?php endif; ?>
<?php include __DIR__ . '/inc/footer.php'; ?>
