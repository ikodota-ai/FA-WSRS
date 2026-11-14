<?php
/**
 * 博翔零售快速报销售系统
 * 文件：orders.php
 * 博翔软件 · 2026
 */
require_once __DIR__ . '/inc/guard.php';
$pageTitle = '销售查询 · 博翔零售';
$active = 'orders';

$storeId = (int)($_GET['store_id'] ?? 0);
$date = trim((string)($_GET['date'] ?? ''));

$sql = 'SELECT so.id, so.order_no, so.total_qty, so.total_amount, so.status, so.source, so.biz_date, so.created_at, s.name AS store_name
        FROM sale_order so JOIN store s ON s.id = so.store_id WHERE so.tenant_id = ?';
$params = [$tenantId];
if ($storeId > 0) { $sql .= ' AND so.store_id = ?'; $params[] = $storeId; }
if ($date !== '') { $sql .= ' AND so.biz_date = ?'; $params[] = $date; }
$sql .= ' ORDER BY so.id DESC LIMIT 200';
$st = db()->prepare($sql);
$st->execute($params);
$rows = $st->fetchAll();

$stStores = db()->prepare('SELECT id, name FROM store WHERE tenant_id = ? ORDER BY id');
$stStores->execute([$tenantId]);
$stores = $stStores->fetchAll();

include __DIR__ . '/inc/header.php';
?>
<h1>销售查询</h1>
<div class="panel">
  <form method="get" class="toolbar">
    <div class="field" style="margin:0;"><label>门店</label>
      <select name="store_id">
        <option value="0">全部门店</option>
        <?php foreach ($stores as $s): ?>
        <option value="<?= (int)$s['id'] ?>" <?= $storeId === (int)$s['id'] ? 'selected' : '' ?>><?= htmlspecialchars($s['name']) ?></option>
        <?php endforeach; ?>
      </select>
    </div>
    <div class="field" style="margin:0;"><label>日期</label><input type="date" name="date" value="<?= htmlspecialchars($date) ?>"></div>
    <button class="btn btn-p" type="submit">查询</button>
    <a class="btn btn-o" href="/admin/orders.php">重置</a>
  </form>
</div>
<div class="panel">
  <table>
    <tr><th>单号</th><th>门店</th><th>件数</th><th>金额</th><th>状态</th><th>来源</th><th>业务日期</th><th>提交时间</th></tr>
    <?php foreach ($rows as $o): ?>
    <tr>
      <td><?= htmlspecialchars($o['order_no']) ?></td>
      <td><?= htmlspecialchars($o['store_name']) ?></td>
      <td><?= (int)$o['total_qty'] ?></td>
      <td>¥<?= number_format((float)$o['total_amount'], 2) ?></td>
      <td><?= htmlspecialchars($o['status']) ?></td>
      <td><?= $o['source'] === 'scan' ? '扫码' : 'OCR' ?></td>
      <td><?= htmlspecialchars($o['biz_date']) ?></td>
      <td><?= htmlspecialchars($o['created_at']) ?></td>
    </tr>
    <?php endforeach; ?>
    <?php if (empty($rows)): ?><tr><td colspan="8" style="color:#9ca3af;">暂无销售单</td></tr><?php endif; ?>
  </table>
</div>
<?php include __DIR__ . '/inc/footer.php'; ?>


