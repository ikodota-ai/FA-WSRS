<?php
/**
 * 博翔零售快速报销售系统
 * 文件：index.php（平台运营端 · 运营报表）
 * 博翔软件 · 2026
 */
require_once __DIR__ . '/inc/guard.php';
$pageTitle = '运营报表 · 博翔总后台';
$active = 'index';
$c = db();

$st = $c->query('SELECT COUNT(*) FROM tenant'); $tenantCount = (int)$st->fetchColumn();
$st = $c->query('SELECT COUNT(*) FROM store'); $storeCount = (int)$st->fetchColumn();
$st = $c->prepare("SELECT COALESCE(SUM(total_qty),0) FROM sale_order WHERE created_at >= DATE_FORMAT(CURDATE(), '%Y-%m-01')"); $st->execute(); $monthQty = (int)$st->fetchColumn();
$st = $c->prepare("SELECT COALESCE(SUM(pay_amount),0) FROM billing_recharge WHERE created_at >= DATE_FORMAT(CURDATE(), '%Y-%m-01')"); $st->execute(); $monthIncome = (float)$st->fetchColumn();
$st = $c->query('SELECT COUNT(*) FROM tenant_account WHERE balance_items < 0'); $overdue = (int)$st->fetchColumn();

$st = $c->query('SELECT t.id, t.code, t.name, t.status, a.balance_items, a.unit_price, (SELECT COUNT(*) FROM store s WHERE s.tenant_id = t.id) AS stores FROM tenant t LEFT JOIN tenant_account a ON a.tenant_id = t.id ORDER BY t.id DESC');
$tenants = $st->fetchAll();

include __DIR__ . '/inc/header.php';
?>
<h1>运营报表</h1>
<div class="cards">
  <div class="card"><div class="n"><?= $tenantCount ?></div><div class="l">商户总数</div></div>
  <div class="card"><div class="n"><?= $monthQty ?></div><div class="l">本月已报件数</div></div>
  <div class="card"><div class="n">¥<?= number_format($monthIncome, 2) ?></div><div class="l">本月充值收入</div></div>
  <div class="card"><div class="n"><?= $overdue ?></div><div class="l">欠费商户</div></div>
</div>
<div class="panel">
  <h2>商户列表</h2>
  <table>
    <tr><th>商户</th><th>编码</th><th>门店数</th><th>剩余件数</th><th>单价/件</th><th>状态</th></tr>
    <?php foreach ($tenants as $t): ?>
    <tr>
      <td><?= htmlspecialchars($t['name']) ?></td>
      <td><?= htmlspecialchars($t['code']) ?></td>
      <td><?= (int)$t['stores'] ?></td>
      <td><?= (int)$t['balance_items'] ?></td>
      <td><?= $t['unit_price'] === null ? '—' : '¥' . $t['unit_price'] ?></td>
      <td><?= $t['status'] == 1 ? '<span class="tag g">正常</span>' : '<span class="tag r">停用</span>' ?></td>
    </tr>
    <?php endforeach; ?>
  </table>
</div>
<?php include __DIR__ . '/inc/footer.php'; ?>
