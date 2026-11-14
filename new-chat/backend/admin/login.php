<?php
/**
 * 博翔零售快速报销售系统
 * 文件：login.php（批发商后台）
 * 博翔软件 · 2026
 *
 * 批发商后台登录：连续失败 5 次锁定 15 分钟。
 */
require_once __DIR__ . '/../lib/db.php';
require_once __DIR__ . '/../lib/admin_auth.php';
admin_start();
if (!empty($_SESSION['admin_user'])) {
    header('Location: /admin/index.php');
    exit;
}
$error = '';
if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    $u = trim((string)($_POST['username'] ?? ''));
    $p = (string)($_POST['password'] ?? '');
    $st = db()->prepare('SELECT id, tenant_id, username, password_hash, failed_attempts, locked_until FROM user WHERE username = ? AND role = ? AND status = 1 LIMIT 1');
    $st->execute([$u, 'tenant']);
    $user = $st->fetch();
    if (!$user) {
        $error = '账号或密码错误';
    } elseif (!empty($user['locked_until']) && strtotime($user['locked_until']) > time()) {
        $error = '尝试次数过多，请 15 分钟后再试';
    } elseif (!password_verify($p, $user['password_hash'])) {
        $attempts = (int)$user['failed_attempts'] + 1;
        $lock = $attempts >= 5 ? date('Y-m-d H:i:s', time() + 900) : null;
        db()->prepare('UPDATE user SET failed_attempts = ?, locked_until = ? WHERE id = ?')->execute([$attempts, $lock, $user['id']]);
        $error = '账号或密码错误';
    } else {
        db()->prepare('UPDATE user SET failed_attempts = 0, locked_until = NULL WHERE id = ?')->execute([$user['id']]);
        $_SESSION['admin_user'] = ['id' => (int)$user['id'], 'tenant_id' => (int)$user['tenant_id'], 'username' => $user['username']];
        header('Location: /admin/index.php');
        exit;
    }
}
?>
<!DOCTYPE html>
<html lang="zh">
<head>
<meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>登录 · 博翔零售快速报销售系统</title>
<style>
  body { font-family: -apple-system, "PingFang SC", "Microsoft YaHei", sans-serif; background: linear-gradient(135deg,#4f46e5,#7c3aed); min-height:100vh; display:flex; align-items:center; justify-content:center; }
  .box { background:#fff; border-radius:16px; padding:34px 36px; width:360px; box-shadow:0 24px 60px rgba(0,0,0,.2); }
  .logo { font-size:20px; font-weight:800; text-align:center; margin-bottom:6px; }
  .sub { text-align:center; color:#6b7280; font-size:13px; margin-bottom:22px; }
  label { display:block; font-size:12px; color:#6b7280; margin-bottom:4px; }
  input { width:100%; border:1px solid #e5e7eb; border-radius:8px; padding:10px 12px; margin-bottom:14px; font-size:14px; }
  button { width:100%; background:#4f46e5; color:#fff; border:none; border-radius:8px; padding:11px; font-size:15px; font-weight:600; cursor:pointer; }
  .err { background:#fef2f2; color:#dc2626; border-radius:8px; padding:9px 12px; margin-bottom:12px; font-size:13px; }
</style>
</head>
<body>
<div class="box">
  <div class="logo">博翔零售快速报销售系统</div>
  <div class="sub">批发商后台 · 博翔软件</div>
  <?php if ($error): ?><div class="err"><?= htmlspecialchars($error) ?></div><?php endif; ?>
  <form method="post">
    <label>账号</label><input name="username" placeholder="批发商账号" required>
    <label>密码</label><input name="password" type="password" placeholder="密码" required>
    <button type="submit">登 录</button>
  </form>
</div>
</body>
</html>
