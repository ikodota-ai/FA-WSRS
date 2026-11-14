<?php
$pageTitle = $pageTitle ?? '博翔总后台';
$active = $active ?? '';
?>
<!DOCTYPE html>
<html lang="zh">
<head>
<meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title><?= htmlspecialchars($pageTitle) ?></title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body { font-family: -apple-system, "PingFang SC", "Microsoft YaHei", sans-serif; background: #f4f5f7; color: #1f2937; }
  .layout { display: flex; min-height: 100vh; }
  .side { width: 200px; background: #0f172a; color: #94a3b8; flex-shrink: 0; }
  .brand { color: #fff; font-weight: 700; font-size: 17px; padding: 20px 18px; border-bottom: 1px solid #1e293b; }
  .m { display: block; padding: 13px 18px; color: #cbd5e1; text-decoration: none; font-size: 14px; border-left: 3px solid transparent; }
  .m:hover { background: #1e293b; }
  .m.on { background: #1e293b; color: #fff; border-left-color: #f59e0b; }
  .main { flex: 1; padding: 24px 28px; }
  h1 { font-size: 20px; margin-bottom: 18px; }
  .cards { display: grid; grid-template-columns: repeat(4, 1fr); gap: 14px; margin-bottom: 20px; }
  .card { background: #fff; border: 1px solid #eef0f4; border-radius: 12px; padding: 16px; }
  .card .n { font-size: 26px; font-weight: 800; }
  .card .l { font-size: 12px; color: #6b7280; margin-top: 4px; }
  .panel { background: #fff; border: 1px solid #eef0f4; border-radius: 12px; padding: 16px 18px; margin-bottom: 18px; }
  .panel h2 { font-size: 15px; margin-bottom: 12px; }
  table { width: 100%; border-collapse: collapse; font-size: 13px; }
  th, td { text-align: left; padding: 9px 10px; border-bottom: 1px solid #f0f1f5; }
  th { color: #6b7280; font-weight: 600; background: #fafafa; }
  .btn { display: inline-block; border: none; border-radius: 8px; padding: 8px 14px; font-size: 13px; font-weight: 600; cursor: pointer; text-decoration: none; }
  .btn-p { background: #f59e0b; color: #fff; }
  .btn-o { background: #fff; color: #f59e0b; border: 1px solid #fcd34d; }
  .field { margin-bottom: 12px; }
  .field label { display: block; font-size: 12px; color: #6b7280; margin-bottom: 4px; }
  .field input, .field select { width: 100%; border: 1px solid #e5e7eb; border-radius: 8px; padding: 8px 10px; font-size: 14px; }
  .grid2 { display: grid; grid-template-columns: 1fr 1fr; gap: 14px; }
  .msg { padding: 10px 14px; border-radius: 8px; margin-bottom: 14px; font-size: 13px; }
  .msg.ok { background: #ecfdf5; color: #059669; }
  .msg.err { background: #fef2f2; color: #dc2626; }
  .tag { font-size: 10px; border-radius: 5px; padding: 2px 6px; }
  .tag.g { background: #ecfdf5; color: #059669; }
  .tag.r { background: #fef2f2; color: #dc2626; }
  .form { max-width: 640px; }
</style>
</head>
<body>
<div class="layout">
  <aside class="side">
    <div class="brand">博翔总后台</div>
    <a class="m <?= $active === 'index' ? 'on' : '' ?>" href="/platform/index.php">运营报表</a>
    <a class="m <?= $active === 'tenants' ? 'on' : '' ?>" href="/platform/tenants.php">商户管理</a>
    <a class="m <?= $active === 'plans' ? 'on' : '' ?>" href="/platform/plans.php">充值档位</a>
    <a class="m <?= $active === 'accounts' ? 'on' : '' ?>" href="/platform/accounts.php">账户流水</a>
    <a class="m" href="/platform/logout.php">退出登录</a>
  </aside>
  <main class="main">
