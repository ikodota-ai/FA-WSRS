<?php
$pageTitle = $pageTitle ?? '博翔零售快速报销售系统';
$active = $active ?? '';
?>
<!DOCTYPE html>
<html lang="zh">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title><?= htmlspecialchars($pageTitle) ?></title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body { font-family: -apple-system, "PingFang SC", "Microsoft YaHei", sans-serif; background: #f4f5f7; color: #1f2937; }
  .layout { display: flex; min-height: 100vh; }
  .side { width: 190px; background: #111827; color: #9ca3af; flex-shrink: 0; }
  .brand { color: #fff; font-weight: 700; font-size: 17px; padding: 20px 18px; border-bottom: 1px solid #1f2937; }
  .m { display: block; padding: 13px 18px; color: #cbd5e1; text-decoration: none; font-size: 14px; border-left: 3px solid transparent; }
  .m:hover { background: #1f2937; }
  .m.on { background: #1f2937; color: #fff; border-left-color: #4f46e5; }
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
  .btn-p { background: #4f46e5; color: #fff; }
  .btn-o { background: #fff; color: #4f46e5; border: 1px solid #c7d2fe; }
  .field { margin-bottom: 12px; }
  .field label { display: block; font-size: 12px; color: #6b7280; margin-bottom: 4px; }
  .field input, .field select, .field textarea { width: 100%; border: 1px solid #e5e7eb; border-radius: 8px; padding: 8px 10px; font-size: 14px; }
  .grid2 { display: grid; grid-template-columns: 1fr 1fr; gap: 14px; }
  .msg { padding: 10px 14px; border-radius: 8px; margin-bottom: 14px; font-size: 13px; }
  .msg.ok { background: #ecfdf5; color: #059669; }
  .msg.err { background: #fef2f2; color: #dc2626; }
  .form { max-width: 640px; }
  .toolbar { display: flex; gap: 10px; margin-bottom: 14px; flex-wrap: wrap; align-items: flex-end; }
</style>
</head>
<body>
<div class="layout">
  <aside class="side">
    <div class="brand">博翔零售</div>
    <a class="m <?= $active === 'index' ? 'on' : '' ?>" href="/admin/index.php">工作台</a>
    <a class="m <?= $active === 'stores' ? 'on' : '' ?>" href="/admin/stores.php">门店管理</a>
    <a class="m <?= $active === 'products' ? 'on' : '' ?>" href="/admin/products.php">商品资料</a>
    <a class="m <?= $active === 'orders' ? 'on' : '' ?>" href="/admin/orders.php">销售查询</a>
    <a class="m <?= $active === 'erp' ? 'on' : '' ?>" href="/admin/erp.php">ERP 对接</a>
    <a class="m <?= $active === 'recharge' ? 'on' : '' ?>" href="/admin/recharge.php">在线充值</a>
    <a class="m" href="/admin/screen.php" target="_blank">智慧大屏</a>
    <a class="m" href="/admin/logout.php">退出登录</a>
  </aside>
  <main class="main">



