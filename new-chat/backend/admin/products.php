<?php
/**
 * 博翔零售快速报销售系统
 * 文件：products.php
 * 博翔软件 · 2026
 */
require_once __DIR__ . '/inc/guard.php';
$pageTitle = '商品资料 · 博翔零售';
$active = 'products';
$msg = ''; $msgType = '';

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $code = trim((string)($_POST['code'] ?? ''));
    $name = trim((string)($_POST['name'] ?? ''));
    $category = trim((string)($_POST['category'] ?? ''));
    $brand = trim((string)($_POST['brand'] ?? ''));
    $retailPrice = (float)($_POST['retail_price'] ?? 0);
    $skuText = (string)($_POST['skus'] ?? '');
    $skuLines = array_values(array_filter(array_map('trim', explode("\n", str_replace("\r", '', $skuText)))));
    if ($code === '' || $name === '') {
        $msg = '货号和款名必填'; $msgType = 'err';
    } elseif (empty($skuLines)) {
        $msg = '至少填写一个 SKU'; $msgType = 'err';
    } else {
        try {
            $pdo = db();
            $pdo->beginTransaction();
            $pdo->prepare('INSERT INTO product (tenant_id, code, name, category, brand, retail_price) VALUES (?,?,?,?,?,?)')
                ->execute([$tenantId, $code, $name, $category, $brand, $retailPrice]);
            $productId = (int)$pdo->lastInsertId();
            $stSku = $pdo->prepare('INSERT INTO product_sku (tenant_id, product_id, color_name, size_name, sku_code, barcode) VALUES (?,?,?,?,?,?)');
            foreach ($skuLines as $line) {
                $p = array_map('trim', explode('|', $line));
                $barcode = $p[0] ?? '';
                $color = $p[1] ?? '';
                $size = $p[2] ?? '';
                if ($barcode === '') continue;
                $stSku->execute([$tenantId, $productId, $color, $size, $code.'-'.$color.'-'.$size, $barcode]);
            }
            $pdo->commit();
            $msg = '商品已建档'; $msgType = 'ok';
        } catch (Exception $e) {
            if (db()->inTransaction()) db()->rollBack();
            $msg = '建档失败：' . $e->getMessage(); $msgType = 'err';
        }
    }
}

$st = db()->prepare('SELECT p.id, p.code, p.name, p.category, p.retail_price, COUNT(ps.id) AS sku_count FROM product p LEFT JOIN product_sku ps ON ps.product_id = p.id AND ps.tenant_id = p.tenant_id WHERE p.tenant_id = ? GROUP BY p.id ORDER BY p.id DESC');
$st->execute([$tenantId]);
$rows = $st->fetchAll();

include __DIR__ . '/inc/header.php';
?>
<h1>商品资料</h1>
<?php if ($msg): ?><div class="msg <?= $msgType ?>"><?= htmlspecialchars($msg) ?></div><?php endif; ?>

<div class="panel">
  <h2>新建商品</h2>
  <form method="post" class="form">
    <?= csrf_field() ?>
    <div class="grid2">
      <div class="field"><label>货号 *</label><input name="code" required></div>
      <div class="field"><label>款名 *</label><input name="name" required></div>
      <div class="field"><label>品类</label><input name="category"></div>
      <div class="field"><label>品牌</label><input name="brand"></div>
      <div class="field"><label>吊牌价（元）</label><input name="retail_price" type="number" step="0.01"></div>
    </div>
    <div class="field"><label>SKU（每行一个：条码|颜色|尺码）</label><textarea name="skus" rows="5" placeholder="10010101|红色|S&#10;10010102|红色|M"></textarea></div>
    <button class="btn btn-p" type="submit">保存商品</button>
  </form>
</div>

<div class="panel">
  <h2>商品列表</h2>
  <table>
    <tr><th>货号</th><th>款名</th><th>品类</th><th>吊牌价</th><th>SKU 数</th></tr>
    <?php foreach ($rows as $p): ?>
    <tr><td><?= htmlspecialchars($p['code']) ?></td><td><?= htmlspecialchars($p['name']) ?></td><td><?= htmlspecialchars($p['category']) ?></td><td>¥<?= number_format((float)$p['retail_price'], 2) ?></td><td><?= (int)$p['sku_count'] ?></td></tr>
    <?php endforeach; ?>
    <?php if (empty($rows)): ?><tr><td colspan="5" style="color:#9ca3af;">暂无商品</td></tr><?php endif; ?>
  </table>
</div>
<?php include __DIR__ . '/inc/footer.php'; ?>


