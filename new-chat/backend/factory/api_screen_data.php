<?php
/**
 * 博翔零售快速报销售系统
 * 文件：api_screen_data.php（厂家端大屏数据）
 * 博翔软件 · 2026
 */
require_once __DIR__ . '/../lib/db.php';
require_once __DIR__ . '/../lib/factory_auth.php';
factory_require_login_api();
$fid = factory_id();
$c = db();

$st = $c->prepare('SELECT COUNT(*) FROM tenant WHERE factory_id = ?'); $st->execute([$fid]); $tenantCount = (int)$st->fetchColumn();
$st = $c->prepare('SELECT COUNT(*) FROM store s JOIN tenant t ON t.id = s.tenant_id WHERE t.factory_id = ?'); $st->execute([$fid]); $storeCount = (int)$st->fetchColumn();
$st = $c->prepare('SELECT COALESCE(SUM(so.total_qty),0), COALESCE(SUM(so.total_amount),0), COUNT(*) FROM sale_order so JOIN tenant t ON t.id = so.tenant_id WHERE t.factory_id = ? AND so.biz_date = CURDATE()'); $st->execute([$fid]); $t = $st->fetch(PDO::FETCH_NUM);
$st = $c->prepare('SELECT COALESCE(MAX(so.id),0) FROM sale_order so JOIN tenant t ON t.id = so.tenant_id WHERE t.factory_id = ?'); $st->execute([$fid]); $lastOrderId = (int)$st->fetchColumn();

$st = $c->prepare('SELECT so.id, so.order_no, so.total_qty, so.total_amount, so.created_at, s.name AS store_name, s.province, t.name AS tenant_name FROM sale_order so JOIN store s ON s.id = so.store_id JOIN tenant t ON t.id = so.tenant_id WHERE t.factory_id = ? ORDER BY so.id DESC LIMIT 20'); $st->execute([$fid]); $recent = $st->fetchAll();

$st = $c->prepare('SELECT s.province, COALESCE(SUM(so.total_qty),0) AS qty, COALESCE(SUM(so.total_amount),0) AS amount FROM sale_order so JOIN tenant t ON t.id = so.tenant_id JOIN store s ON s.id = so.store_id WHERE t.factory_id = ? AND so.biz_date = CURDATE() GROUP BY s.province'); $st->execute([$fid]); $provinceDist = $st->fetchAll();

$st = $c->prepare('SELECT t.name, COALESCE(SUM(so.total_qty),0) AS qty, COALESCE(SUM(so.total_amount),0) AS amount FROM sale_order so JOIN tenant t ON t.id = so.tenant_id WHERE t.factory_id = ? AND so.biz_date = CURDATE() GROUP BY t.id ORDER BY qty DESC LIMIT 10'); $st->execute([$fid]); $tenantRank = $st->fetchAll();

$st = $c->prepare('SELECT s.name, s.province, s.city, s.district, t.name AS tenant_name, COALESCE(SUM(so.total_qty),0) AS qty, COALESCE(SUM(so.total_amount),0) AS amount FROM sale_order so JOIN store s ON s.id = so.store_id JOIN tenant t ON t.id = so.tenant_id WHERE t.factory_id = ? AND so.biz_date = CURDATE() GROUP BY s.id ORDER BY qty DESC LIMIT 10'); $st->execute([$fid]); $storesRank = $st->fetchAll();

$st = $c->prepare('SELECT p.name, COALESCE(SUM(soi.qty),0) AS qty, COALESCE(SUM(soi.amount),0) AS amount FROM sale_order_item soi JOIN sale_order so ON so.id = soi.order_id JOIN tenant t ON t.id = so.tenant_id JOIN product_sku ps ON ps.id = soi.sku_id JOIN product p ON p.id = ps.product_id WHERE t.factory_id = ? AND so.biz_date = CURDATE() GROUP BY p.id ORDER BY qty DESC LIMIT 10'); $st->execute([$fid]); $productsRank = $st->fetchAll();

header('Content-Type: application/json; charset=utf-8');
echo json_encode(['code' => 0, 'data' => [
    'totals' => ['today_qty' => (int)$t[0], 'today_amount' => (float)$t[1], 'today_orders' => (int)$t[2], 'tenant_count' => $tenantCount, 'store_count' => $storeCount],
    'last_order_id' => $lastOrderId,
    'recent' => $recent,
    'province_dist' => $provinceDist,
    'tenant_rank' => $tenantRank,
    'stores_rank' => $storesRank,
    'products_rank' => $productsRank,
]], JSON_UNESCAPED_UNICODE);

