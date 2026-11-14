<?php
/**
 * 博翔零售快速报销售系统
 * 文件：index.php（厂家端 · 全国看板）
 * 博翔软件 · 2026
 *
 * 厂家看名下所有批发商的全国/分省/分批发商数据。
 */
require_once __DIR__ . '/inc/guard.php';
$pageTitle = '全国看板 · 博翔厂家端';
$active = 'index';
$c = db();
$monthStart = date('Y-m-01');

$st = $c->prepare('SELECT COUNT(*) FROM tenant WHERE factory_id = ?'); $st->execute([$factoryId]); $tenantCount = (int)$st->fetchColumn();
$st = $c->prepare('SELECT COUNT(*) FROM store s JOIN tenant t ON t.id = s.tenant_id WHERE t.factory_id = ?'); $st->execute([$factoryId]); $storeCount = (int)$st->fetchColumn();
$st = $c->prepare('SELECT COALESCE(SUM(so.total_qty),0), COALESCE(SUM(so.total_amount),0), COUNT(*) FROM sale_order so JOIN tenant t ON t.id = so.tenant_id WHERE t.factory_id = ? AND so.biz_date = CURDATE()'); $st->execute([$factoryId]); $t = $st->fetch(PDO::FETCH_NUM); $todayQty=(int)$t[0]; $todayAmt=(float)$t[1]; $todayCnt=(int)$t[2];
$st = $c->prepare("SELECT COALESCE(SUM(so.total_qty),0), COALESCE(SUM(so.total_amount),0) FROM sale_order so JOIN tenant t ON t.id = so.tenant_id WHERE t.factory_id = ? AND so.created_at >= ?"); $st->execute([$factoryId, $monthStart]); $m = $st->fetch(PDO::FETCH_NUM); $monthQty=(int)$m[0]; $monthAmt=(float)$m[1];

$st = $c->prepare('SELECT s.province, COALESCE(SUM(so.total_qty),0) AS qty, COALESCE(SUM(so.total_amount),0) AS amount, COUNT(DISTINCT t.id) AS tenants FROM sale_order so JOIN tenant t ON t.id = so.tenant_id JOIN store s ON s.id = so.store_id WHERE t.factory_id = ? AND so.created_at >= ? GROUP BY s.province ORDER BY qty DESC');
$st->execute([$factoryId, $monthStart]); $provinceRows = $st->fetchAll();

$st = $c->prepare('SELECT t.name, COUNT(DISTINCT s.id) AS stores, COALESCE(SUM(so.total_qty),0) AS qty, COALESCE(SUM(so.total_amount),0) AS amount FROM tenant t LEFT JOIN store s ON s.tenant_id = t.id LEFT JOIN sale_order so ON so.tenant_id = t.id AND so.created_at >= ? WHERE t.factory_id = ? GROUP BY t.id ORDER BY qty DESC');
$st->execute([$monthStart, $factoryId]); $tenantRows = $st->fetchAll();

include __DIR__ . '/inc/header.php';
?>
<h1>全国看板</h1>
<div class="cards">
  <div class="card"><div class="n"><?= $tenantCount ?></div><div class="l">批发商数</div></div>
  <div class="card"><div class="n"><?= $storeCount ?></div><div class="l">门店数</div></div>
  <div class="card"><div class="n"><?= $todayQty ?></div><div class="l">今日销量（件）</div></div>
  <div class="card"><div class="n">¥<?= number_format($todayAmt, 2) ?></div><div class="l">今日销售额</div></div>
</div>

<div class="panel">
  <h2>本月分省汇总（销量 / 金额 / 批发商数）</h2>
  <table>
    <tr><th>省份</th><th>销量</th><th>金额</th><th>批发商数</th></tr>
    <?php foreach ($provinceRows as $r): ?>
    <tr><td><?= htmlspecialchars($r['province']) ?></td><td><?= (int)$r['qty'] ?></td><td>¥<?= number_format((float)$r['amount'], 2) ?></td><td><?= (int)$r['tenants'] ?></td></tr>
    <?php endforeach; ?>
    <?php if (empty($provinceRows)): ?><tr><td colspan="4" style="color:#9ca3af;">暂无数据</td></tr><?php endif; ?>
  </table>
</div>

<div class="panel">
  <h2>本月分批发商汇总</h2>
  <table>
    <tr><th>批发商</th><th>门店数</th><th>销量</th><th>金额</th></tr>
    <?php foreach ($tenantRows as $r): ?>
    <tr><td><?= htmlspecialchars($r['name']) ?></td><td><?= (int)$r['stores'] ?></td><td><?= (int)$r['qty'] ?></td><td>¥<?= number_format((float)$r['amount'], 2) ?></td></tr>
    <?php endforeach; ?>
  </table>
</div>
<?php include __DIR__ . '/inc/footer.php'; ?>
