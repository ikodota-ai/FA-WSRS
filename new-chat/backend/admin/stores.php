<?php
/**
 * 博翔零售快速报销售系统
 * 文件：stores.php
 * 博翔软件 · 2026
 */
require_once __DIR__ . '/inc/guard.php';
$pageTitle = '门店管理 · 博翔零售';
$active = 'stores';
$msg = ''; $msgType = '';

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    csrf_check();
    $action = $_POST['action'] ?? '';
    if ($action === 'create') {
        $code = trim((string)($_POST['code'] ?? ''));
        $name = trim((string)($_POST['name'] ?? ''));
        $province = trim((string)($_POST['province'] ?? ''));
        $city = trim((string)($_POST['city'] ?? ''));
        $district = trim((string)($_POST['district'] ?? ''));
        $password = (string)($_POST['password'] ?? '');
        if ($code === '' || $name === '' || $password === '') {
            $msg = '编码、名称、初始密码必填'; $msgType = 'err';
        } else {
            try {
                $pdo = db();
                $pdo->beginTransaction();
                $pdo->prepare('INSERT INTO store (tenant_id, code, name, province, city, district, login_password) VALUES (?,?,?,?,?,?,?)')
                    ->execute([$tenantId, $code, $name, $province, $city, $district, password_hash($password, PASSWORD_DEFAULT)]);
                $storeId = (int)$pdo->lastInsertId();
                $pdo->prepare('INSERT INTO salesperson (store_id, name, is_default) VALUES (?,?,1)')
                    ->execute([$storeId, '默认营业员']);
                $pdo->commit();
                $msg = '门店已创建（已自动生成默认营业员）'; $msgType = 'ok';
            } catch (Exception $e) {
                if (db()->inTransaction()) db()->rollBack();
                $msg = '创建失败：' . $e->getMessage(); $msgType = 'err';
            }
        }
    } elseif ($action === 'reset') {
        $storeId = (int)($_POST['store_id'] ?? 0);
        $password = (string)($_POST['new_password'] ?? '');
        if ($storeId > 0 && $password !== '') {
            $st = db()->prepare('UPDATE store SET login_password = ? WHERE id = ? AND tenant_id = ?');
            $st->execute([password_hash($password, PASSWORD_DEFAULT), $storeId, $tenantId]);
            $msg = '密码已重置'; $msgType = 'ok';
        }
    }
}

$st = db()->prepare('SELECT s.id, s.code, s.name, s.province, s.city, s.district, (SELECT name FROM salesperson sp WHERE sp.store_id = s.id AND sp.is_default = 1 LIMIT 1) AS default_sp FROM store s WHERE s.tenant_id = ? ORDER BY s.id DESC');
$st->execute([$tenantId]);
$rows = $st->fetchAll();

include __DIR__ . '/inc/header.php';
?>
<h1>门店管理</h1>
<?php if ($msg): ?><div class="msg <?= $msgType ?>"><?= htmlspecialchars($msg) ?></div><?php endif; ?>

<div class="panel">
  <h2>新建门店</h2>
  <form method="post" class="form">
    <?= csrf_field() ?>
    <input type="hidden" name="action" value="create">
    <div class="grid2">
      <div class="field"><label>门店编码 *</label><input name="code" required></div>
      <div class="field"><label>门店名称 *</label><input name="name" required></div>
      <div class="field"><label>省</label><input name="province"></div>
      <div class="field"><label>市</label><input name="city"></div>
      <div class="field"><label>区县</label><input name="district"></div>
      <div class="field"><label>初始登录密码 *</label><input name="password" type="password" required></div>
    </div>
    <button class="btn btn-p" type="submit">创建门店</button>
  </form>
</div>

<div class="panel">
  <h2>门店列表</h2>
  <table>
    <tr><th>编码</th><th>名称</th><th>省/市/区县</th><th>默认营业员</th><th>重置密码</th></tr>
    <?php foreach ($rows as $s): ?>
    <tr>
      <td><?= htmlspecialchars($s['code']) ?></td>
      <td><?= htmlspecialchars($s['name']) ?></td>
      <td><?= htmlspecialchars($s['province'].' '.$s['city'].' '.$s['district']) ?></td>
      <td><?= htmlspecialchars($s['default_sp'] ?? '—') ?></td>
      <td>
        <form method="post" style="display:flex;gap:6px;">
          <?= csrf_field() ?>
          <input type="hidden" name="action" value="reset">
          <input type="hidden" name="store_id" value="<?= (int)$s['id'] ?>">
          <input name="new_password" placeholder="新密码" style="width:130px;">
          <button class="btn btn-o" type="submit">重置</button>
        </form>
      </td>
    </tr>
    <?php endforeach; ?>
    <?php if (empty($rows)): ?><tr><td colspan="5" style="color:#9ca3af;">暂无门店</td></tr><?php endif; ?>
  </table>
</div>
<?php include __DIR__ . '/inc/footer.php'; ?>


