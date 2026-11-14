<?php
/**
 * 博翔零售快速报销售系统
 * 文件：tenants.php（平台运营端 · 商户管理）
 * 博翔软件 · 2026
 *
 * 商户开户 / 停用 / 通知接收人（公众号 openid、短信手机号）设置。
 */
require_once __DIR__ . '/inc/guard.php';
$pageTitle = '商户管理 · 博翔总后台';
$active = 'tenants';
$msg = ''; $msgType = '';

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    platform_csrf_check();
    $action = $_POST['action'] ?? '';
    if ($action === 'create') {
        $code = trim((string)($_POST['code'] ?? ''));
        $name = trim((string)($_POST['name'] ?? ''));
        $appid = trim((string)($_POST['mini_appid'] ?? ''));
        $openid = trim((string)($_POST['notify_openid'] ?? ''));
        $phone = trim((string)($_POST['notify_phone'] ?? ''));
        $unitPrice = $_POST['unit_price'] === '' ? null : (float)$_POST['unit_price'];
        $low = max(0, (int)($_POST['low_threshold'] ?? 100));
        $over = max(0, (int)($_POST['overdraft_items'] ?? 0));
        $block = (int)($_POST['block_when_exceed'] ?? 0);
        if ($code === '' || $name === '') { $msg = '编码和名称必填'; $msgType = 'err'; }
        else {
            try {
                $pdo = db(); $pdo->beginTransaction();
                $pdo->prepare('INSERT INTO tenant (code, name, mini_appid, notify_openid, notify_phone) VALUES (?,?,?,?,?)')->execute([$code, $name, $appid, $openid, $phone]);
                $tid = (int)$pdo->lastInsertId();
                $pdo->prepare('INSERT INTO tenant_account (tenant_id, balance_items, unit_price, low_threshold, overdraft_items, block_when_exceed) VALUES (?,0,?,?,?,?)')->execute([$tid, $unitPrice, $low, $over, $block]);
                $pdo->prepare("INSERT INTO user (tenant_id, role, username, password_hash) VALUES (?, 'tenant', ?, '__SET_VIA_RESET_SCRIPT__')")->execute([$tid, 'admin_' . $code]);
                $pdo->commit();
                $msg = '商户已开户（后台账号 admin_' . $code . ' 待设密码）'; $msgType = 'ok';
            } catch (Exception $e) {
                if (db()->inTransaction()) db()->rollBack();
                $msg = '开户失败：' . $e->getMessage(); $msgType = 'err';
            }
        }
    } elseif ($action === 'toggle') {
        db()->prepare('UPDATE tenant SET status = 1 - status WHERE id = ?')->execute([(int)($_POST['tenant_id'] ?? 0)]);
        $msg = '状态已切换'; $msgType = 'ok';
    } elseif ($action === 'notify') {
        $ntid = (int)($_POST['tenant_id'] ?? 0);
        $openid = trim((string)($_POST['notify_openid'] ?? ''));
        $phone = trim((string)($_POST['notify_phone'] ?? ''));
        db()->prepare('UPDATE tenant SET notify_openid = ?, notify_phone = ? WHERE id = ?')->execute([$openid, $phone, $ntid]);
        $msg = '通知接收人已保存'; $msgType = 'ok';
    }
}

$tenants = db()->query('SELECT t.id, t.code, t.name, t.status, t.notify_openid, t.notify_phone, a.balance_items, a.unit_price, a.low_threshold, a.overdraft_items, a.block_when_exceed FROM tenant t LEFT JOIN tenant_account a ON a.tenant_id = t.id ORDER BY t.id DESC')->fetchAll();

include __DIR__ . '/inc/header.php';
?>
<h1>商户管理</h1>
<?php if ($msg): ?><div class="msg <?= $msgType ?>"><?= htmlspecialchars($msg) ?></div><?php endif; ?>

<div class="panel">
  <h2>开户</h2>
  <form method="post" class="form">
    <?= platform_csrf_field() ?>
    <input type="hidden" name="action" value="create">
    <div class="grid2">
      <div class="field"><label>商户编码 *</label><input name="code" required></div>
      <div class="field"><label>商户名称 *</label><input name="name" required></div>
      <div class="field"><label>小程序 appid（可空）</label><input name="mini_appid"></div>
      <div class="field"><label>公众号 openid（通知接收）</label><input name="notify_openid"></div>
      <div class="field"><label>通知手机号（短信）</label><input name="notify_phone"></div>
      <div class="field"><label>计费单价（元/件，空=平台默认）</label><input name="unit_price" type="number" step="0.01"></div>
      <div class="field"><label>余额提醒阈值（件）</label><input name="low_threshold" value="100"></div>
      <div class="field"><label>欠费额度（件）</label><input name="overdraft_items" value="0"></div>
      <div class="field"><label>超欠费额度停用上报</label>
        <select name="block_when_exceed"><option value="0">否（仅提醒）</option><option value="1">是</option></select>
      </div>
    </div>
    <button class="btn btn-p" type="submit">开户</button>
  </form>
</div>

<div class="panel">
  <h2>通知接收人设置</h2>
  <form method="post" style="max-width:640px;">
    <?= platform_csrf_field() ?>
    <input type="hidden" name="action" value="notify">
    <div class="field"><label>选择商户</label>
      <select name="tenant_id">
        <?php foreach ($tenants as $t): ?><option value="<?= (int)$t['id'] ?>"><?= htmlspecialchars($t['name']) ?></option><?php endforeach; ?>
      </select>
    </div>
    <div class="field"><label>公众号 openid</label><input name="notify_openid" placeholder="商户关注公众号后获得"></div>
    <div class="field"><label>短信手机号</label><input name="notify_phone"></div>
    <button class="btn btn-p" type="submit">保存通知设置</button>
  </form>
</div>

<div class="panel">
  <h2>商户列表</h2>
  <table>
    <tr><th>商户</th><th>编码</th><th>剩余件数</th><th>单价/件</th><th>openid</th><th>手机号</th><th>状态</th><th>操作</th></tr>
    <?php foreach ($tenants as $t): ?>
    <tr>
      <td><?= htmlspecialchars($t['name']) ?></td>
      <td><?= htmlspecialchars($t['code']) ?></td>
      <td><?= (int)$t['balance_items'] ?></td>
      <td><?= $t['unit_price'] === null ? '默认' : '¥' . $t['unit_price'] ?></td>
      <td><?= htmlspecialchars($t['notify_openid'] ?: '—') ?></td>
      <td><?= htmlspecialchars($t['notify_phone'] ?: '—') ?></td>
      <td><?= $t['status'] == 1 ? '<span class="tag g">正常</span>' : '<span class="tag r">停用</span>' ?></td>
      <td><form method="post" style="margin:0;"><?= platform_csrf_field() ?><input type="hidden" name="action" value="toggle"><input type="hidden" name="tenant_id" value="<?= (int)$t['id'] ?>"><button class="btn btn-o" type="submit"><?= $t['status'] == 1 ? '停用' : '恢复' ?></button></form></td>
    </tr>
    <?php endforeach; ?>
  </table>
</div>
<?php include __DIR__ . '/inc/footer.php'; ?>
