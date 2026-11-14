<?php
/**
 * 博翔零售快速报销售系统
 * 文件：erp.php（批发商后台 · ERP 对接配置）
 * 博翔软件 · 2026
 *
 * 配置 ERP 连接、测试商品查询、查看同步日志。
 */
require_once __DIR__ . '/inc/guard.php';
require_once __DIR__ . '/../lib/erp.php';
$pageTitle = 'ERP 对接 · 博翔零售';
$active = 'erp';
$msg = ''; $msgType = '';

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $action = $_POST['action'] ?? '';
    if ($action === 'save') {
        $cfg = json_encode([
            'base_url'    => trim((string)($_POST['base_url'] ?? '')),
            'app_key'     => trim((string)($_POST['app_key'] ?? '')),
            'app_secret'  => trim((string)($_POST['app_secret'] ?? '')),
            'sale_path'   => trim((string)($_POST['sale_path'] ?? '')),
            'return_path' => trim((string)($_POST['return_path'] ?? '')),
            'product_path'=> trim((string)($_POST['product_path'] ?? '')),
        ], JSON_UNESCAPED_UNICODE);
        $erpType = trim((string)($_POST['erp_type'] ?? 'generic'));
        $enabled = (int)($_POST['enabled'] ?? 0);
        db()->prepare('INSERT INTO erp_connector (tenant_id, erp_type, api_config, enabled, updated_at) VALUES (?,?,?,?,NOW()) ON DUPLICATE KEY UPDATE erp_type=VALUES(erp_type), api_config=VALUES(api_config), enabled=VALUES(enabled), updated_at=NOW()')
            ->execute([$tenantId, $erpType, $cfg, $enabled]);
        $msg = '配置已保存'; $msgType = 'ok';
    } elseif ($action === 'query') {
        $barcode = trim((string)($_POST['barcode'] ?? ''));
        $r = erp_query_product($tenantId, $barcode);
        if ($r && $r['name'] !== '') {
            $msg = '查询到：' . $r['name'] . ' / ' . $r['color'] . ' / ' . $r['size'] . ' / ¥' . $r['retail_price']; $msgType = 'ok';
        } else {
            $msg = '未查询到（请确认 ERP 已启用且配置正确）'; $msgType = 'err';
        }
    }
}

$st = db()->prepare('SELECT * FROM erp_connector WHERE tenant_id = ? LIMIT 1');
$st->execute([$tenantId]);
$conn = $st->fetch();
$cfg = json_decode((string)($conn['api_config'] ?? ''), true) ?: [];

$st = db()->prepare('SELECT * FROM erp_sync_log WHERE tenant_id = ? ORDER BY id DESC LIMIT 30');
$st->execute([$tenantId]);
$logs = $st->fetchAll();

include __DIR__ . '/inc/header.php';
?>
<h1>ERP 对接</h1>
<?php if ($msg): ?><div class="msg <?= $msgType ?>"><?= htmlspecialchars($msg) ?></div><?php endif; ?>

<div class="panel">
  <h2>连接配置</h2>
  <form method="post" class="form">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="save">
    <div class="grid2">
      <div class="field"><label>ERP 类型</label>
        <select name="erp_type">
          <option value="generic" <?= ($conn['erp_type'] ?? 'generic') === 'generic' ? 'selected' : '' ?>>通用 HTTP JSON</option>
          <option value="gjp" <?= ($conn['erp_type'] ?? '') === 'gjp' ? 'selected' : '' ?>>管家婆</option>
          <option value="yonyou" <?= ($conn['erp_type'] ?? '') === 'yonyou' ? 'selected' : '' ?>>用友</option>
          <option value="kingdee" <?= ($conn['erp_type'] ?? '') === 'kingdee' ? 'selected' : '' ?>>金蝶</option>
        </select>
      </div>
      <div class="field"><label>Base URL</label><input name="base_url" value="<?= htmlspecialchars($cfg['base_url'] ?? '') ?>"></div>
      <div class="field"><label>App Key</label><input name="app_key" value="<?= htmlspecialchars($cfg['app_key'] ?? '') ?>"></div>
      <div class="field"><label>App Secret</label><input name="app_secret" value="<?= htmlspecialchars($cfg['app_secret'] ?? '') ?>"></div>
      <div class="field"><label>销售单提交路径</label><input name="sale_path" value="<?= htmlspecialchars($cfg['sale_path'] ?? '/api/sale/order') ?>"></div>
      <div class="field"><label>退货单提交路径</label><input name="return_path" value="<?= htmlspecialchars($cfg['return_path'] ?? '/api/sale/return') ?>"></div>
      <div class="field"><label>商品查询路径</label><input name="product_path" value="<?= htmlspecialchars($cfg['product_path'] ?? '/api/product/query') ?>"></div>
      <div class="field"><label>启用</label>
        <select name="enabled"><option value="1" <?= (int)($conn['enabled'] ?? 0) === 1 ? 'selected' : '' ?>>启用</option><option value="0" <?= (int)($conn['enabled'] ?? 0) === 0 ? 'selected' : '' ?>>停用</option></select>
      </div>
    </div>
    <button class="btn btn-p" type="submit">保存配置</button>
  </form>
</div>

<div class="panel">
  <h2>按条码查询商品（测试 ERP 商品资料接口）</h2>
  <form method="post" style="max-width:520px; display:flex; gap:10px;">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="query">
    <input name="barcode" placeholder="输入条码" style="flex:1; border:1px solid #e5e7eb; border-radius:8px; padding:8px 10px;">
    <button class="btn btn-p" type="submit">查询</button>
  </form>
</div>

<div class="panel">
  <h2>同步日志</h2>
  <table>
    <tr><th>业务</th><th>业务ID</th><th>方向</th><th>状态</th><th>详情</th><th>时间</th></tr>
    <?php foreach ($logs as $l): ?>
    <tr>
      <td><?= htmlspecialchars($l['biz_type']) ?></td>
      <td><?= (int)$l['biz_id'] ?></td>
      <td><?= $l['direction'] === 'push' ? '推送' : '拉取' ?></td>
      <td><?= htmlspecialchars($l['status']) ?></td>
      <td style="max-width:320px; overflow:hidden; text-overflow:ellipsis; white-space:nowrap;"><?= htmlspecialchars($l['detail']) ?></td>
      <td><?= htmlspecialchars($l['created_at']) ?></td>
    </tr>
    <?php endforeach; ?>
    <?php if (empty($logs)): ?><tr><td colspan="6" style="color:#9ca3af;">暂无日志</td></tr><?php endif; ?>
  </table>
</div>
<?php include __DIR__ . '/inc/footer.php'; ?>
