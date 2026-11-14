<?php
/**
 * 博翔零售快速报销售系统
 * 文件：plans.php（平台运营端 · 充值档位）
 * 博翔软件 · 2026
 */
require_once __DIR__ . '/inc/guard.php';
$pageTitle = '充值档位 · 博翔总后台';
$active = 'plans';
$msg = ''; $msgType = '';

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    platform_csrf_check();
    $action = $_POST['action'] ?? '';
    if ($action === 'create') {
        $name = trim((string)($_POST['name'] ?? ''));
        $buy = max(0, (int)($_POST['buy_items'] ?? 0));
        $gift = max(0, (int)($_POST['gift_items'] ?? 0));
        $pay = (float)($_POST['pay_amount'] ?? 0);
        $sort = (int)($_POST['sort'] ?? 0);
        if ($name === '' || $buy <= 0) { $msg = '档位名称和购买件数必填'; $msgType = 'err'; }
        else {
            db()->prepare('INSERT INTO billing_plan (name, buy_items, gift_items, pay_amount, sort) VALUES (?,?,?,?,?)')->execute([$name, $buy, $gift, $pay, $sort]);
            $msg = '档位已添加'; $msgType = 'ok';
        }
    } elseif ($action === 'toggle') {
        db()->prepare('UPDATE billing_plan SET status = 1 - status WHERE id = ?')->execute([(int)($_POST['id'] ?? 0)]);
        $msg = '状态已切换'; $msgType = 'ok';
    }
}

$plans = db()->query('SELECT * FROM billing_plan ORDER BY sort ASC, id DESC')->fetchAll();
include __DIR__ . '/inc/header.php';
?>
<h1>充值档位（买多少送多少）</h1>
<?php if ($msg): ?><div class="msg <?= $msgType ?>"><?= htmlspecialchars($msg) ?></div><?php endif; ?>

<div class="panel">
  <h2>新增档位</h2>
  <form method="post" class="form">
    <?= platform_csrf_field() ?>
    <input type="hidden" name="action" value="create">
    <div class="grid2">
      <div class="field"><label>档位名称</label><input name="name" placeholder="如：买1000送200"></div>
      <div class="field"><label>购买件数 *</label><input name="buy_items" type="number"></div>
      <div class="field"><label>赠送件数</label><input name="gift_items" type="number" value="0"></div>
      <div class="field"><label>实付金额（元）</label><input name="pay_amount" type="number" step="0.01"></div>
      <div class="field"><label>排序</label><input name="sort" type="number" value="0"></div>
    </div>
    <button class="btn btn-p" type="submit">添加档位</button>
  </form>
</div>

<div class="panel">
  <h2>档位列表</h2>
  <table>
    <tr><th>名称</th><th>买</th><th>送</th><th>实付</th><th>状态</th><th>操作</th></tr>
    <?php foreach ($plans as $p): ?>
    <tr>
      <td><?= htmlspecialchars($p['name']) ?></td>
      <td><?= (int)$p['buy_items'] ?> 件</td>
      <td><?= (int)$p['gift_items'] ?> 件</td>
      <td>¥<?= number_format((float)$p['pay_amount'], 2) ?></td>
      <td><?= $p['status'] == 1 ? '<span class="tag g">上架</span>' : '<span class="tag r">下架</span>' ?></td>
      <td><form method="post" style="margin:0;"><?= platform_csrf_field() ?><input type="hidden" name="action" value="toggle"><input type="hidden" name="id" value="<?= (int)$p['id'] ?>"><button class="btn btn-o" type="submit"><?= $p['status'] == 1 ? '下架' : '上架' ?></button></form></td>
    </tr>
    <?php endforeach; ?>
  </table>
</div>
<?php include __DIR__ . '/inc/footer.php'; ?>
