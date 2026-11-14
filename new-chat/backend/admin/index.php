<?php
/**
 * 博翔零售快速报销售系统
 * 文件：index.php
 * 博翔软件 · 2026
 */
require_once __DIR__ . '/inc/guard.php';
$pageTitle = '工作台 · 博翔零售';
$active = 'index';

$c = db();

$st = $c->prepare('SELECT COUNT(*) FROM store WHERE tenant_id = ?');
$st->execute([$tenantId]);
$storeCount = (int)$st->fetchColumn();

$st = $c->prepare('SELECT COALESCE(SUM(total_qty),0), COALESCE(SUM(total_amount),0), COUNT(*) FROM sale_order WHERE tenant_id = ? AND biz_date = CURDATE()');
$st->execute([$tenantId]);
$r = $st->fetch(PDO::FETCH_NUM);
$todayQty = (int)$r[0];
$todayAmt = (float)$r[1];
$todayCnt = (int)$r[2];

$st = $c->prepare('SELECT so.order_no, so.total_qty, so.total_amount, so.created_at, s.name AS store_name FROM sale_order so JOIN store s ON s.id = so.store_id WHERE so.tenant_id = ? ORDER BY so.id DESC LIMIT 10');
$st->execute([$tenantId]);
$recent = $st->fetchAll();

include __DIR__ . '/inc/header.php';
?>
<h1>工作台</h1>
<div class="cards">
  <div class="card"><div class="n"><?= $storeCount ?></div><div class="l">门店数</div></div>
  <div class="card"><div class="n"><?= $todayQty ?></div><div class="l">今日销量（件）</div></div>
  <div class="card"><div class="n">¥<?= number_format($todayAmt, 2) ?></div><div class="l">今日销售额</div></div>
  <div class="card"><div class="n"><?= $todayCnt ?></div><div class="l">今日单数</div></div>
</div>
<div class="panel">
  <h2>最近销售单</h2>
  <table>
    <tr><th>单号</th><th>门店</th><th>件数</th><th>金额</th><th>时间</th></tr>
    <?php foreach ($recent as $o): ?>
    <tr><td><?= htmlspecialchars($o['order_no']) ?></td><td><?= htmlspecialchars($o['store_name']) ?></td><td><?= (int)$o['total_qty'] ?></td><td>¥<?= number_format((float)$o['total_amount'], 2) ?></td><td><?= htmlspecialchars($o['created_at']) ?></td></tr>
    <?php endforeach; ?>
    <?php if (empty($recent)): ?><tr><td colspan="5" style="color:#9ca3af;">暂无数据</td></tr><?php endif; ?>
  </table>
</div>
<?php include __DIR__ . '/inc/footer.php'; ?>


