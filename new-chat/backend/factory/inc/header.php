<?php
$pageTitle = $pageTitle ?? '博翔厂家端';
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
  .side { width: 200px; background: #052e16; color: #86efac; flex-shrink: 0; }
  .brand { color: #fff; font-weight: 700; font-size: 17px; padding: 20px 18px; border-bottom: 1px solid #14532d; }
  .m { display: block; padding: 13px 18px; color: #bbf7d0; text-decoration: none; font-size: 14px; border-left: 3px solid transparent; }
  .m:hover { background: #14532d; }
  .m.on { background: #14532d; color: #fff; border-left-color: #22c55e; }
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
</style>
</head>
<body>
<div class="layout">
  <aside class="side">
    <div class="brand">博翔厂家端</div>
    <a class="m <?= $active === 'index' ? 'on' : '' ?>" href="/factory/index.php">全国看板</a>
    <a class="m" href="/factory/screen.php" target="_blank">智慧大屏</a>
    <a class="m <?= $active === 'recharge' ? 'on' : '' ?>" href="/factory/recharge.php">代商户充值</a>
    <a class="m" href="/factory/logout.php">退出登录</a>
  </aside>
  <main class="main">

