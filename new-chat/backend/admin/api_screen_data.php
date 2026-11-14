<?php
/**
 * ============================================================
 *  博翔零售快速报销售系统
 *  智慧大屏数据接口（批发商后台登录态，同源调用）
 *  文件：backend/admin/api_screen_data.php
 *  博翔软件 · 2026
 * ============================================================
 *
 * 返回大屏所需的实时聚合数据：
 *  - totals       今日销量/销售额/单数、门店数
 *  - last_order_id 当前最大销售单 id（前端用于「闪点」检测）
 *  - recent       最近 20 条销售流水
 *  - stores_rank  今日门店排行（含省/市/区县，供地图下钻）
 *  - products_rank 今日爆款排行
 *  - province_dist 今日分省汇总
 */

require_once __DIR__ . '/../lib/db.php';
require_once __DIR__ . '/../lib/admin_auth.php';

// 复用后台登录态：未登录会被重定向到登录页
admin_require_login_api();
$tenantId = admin_tenant_id();

$c = db();

// ---- 1) 今日合计（件数 / 销售额 / 单数） ----
$st = $c->prepare(
    'SELECT COALESCE(SUM(total_qty),0) AS qty,
            COALESCE(SUM(total_amount),0) AS amount,
            COUNT(*) AS cnt
       FROM sale_order
      WHERE tenant_id = ? AND biz_date = CURDATE()'
);
$st->execute([$tenantId]);
$today = $st->fetch();

// ---- 2) 在营门店数 ----
$st = $c->prepare('SELECT COUNT(*) FROM store WHERE tenant_id = ? AND status = 1');
$st->execute([$tenantId]);
$storeCount = (int)$st->fetchColumn();

// ---- 3) 当前最大销售单 id（前端闪点检测的游标） ----
$st = $c->prepare('SELECT COALESCE(MAX(id),0) FROM sale_order WHERE tenant_id = ?');
$st->execute([$tenantId]);
$lastOrderId = (int)$st->fetchColumn();

// ---- 4) 最近 20 条销售流水 ----
$st = $c->prepare(
    'SELECT so.id, so.order_no, so.total_qty, so.total_amount, so.created_at,
            s.name AS store_name, s.province
       FROM sale_order so
       JOIN store s ON s.id = so.store_id
      WHERE so.tenant_id = ?
      ORDER BY so.id DESC
      LIMIT 20'
);
$st->execute([$tenantId]);
$recent = $st->fetchAll();

// ---- 5) 今日门店排行（含省/市/区县，地图下钻用） ----
$st = $c->prepare(
    'SELECT s.name, s.province, s.city, s.district,
            COALESCE(SUM(so.total_qty),0) AS qty,
            COALESCE(SUM(so.total_amount),0) AS amount
       FROM sale_order so
       JOIN store s ON s.id = so.store_id
      WHERE so.tenant_id = ? AND so.biz_date = CURDATE()
      GROUP BY s.id
      ORDER BY qty DESC
      LIMIT 10'
);
$st->execute([$tenantId]);
$storesRank = $st->fetchAll();

// ---- 6) 今日爆款排行 ----
$st = $c->prepare(
    'SELECT p.name,
            COALESCE(SUM(soi.qty),0) AS qty,
            COALESCE(SUM(soi.amount),0) AS amount
       FROM sale_order_item soi
       JOIN sale_order so ON so.id = soi.order_id
       JOIN product_sku ps ON ps.id = soi.sku_id
       JOIN product p ON p.id = ps.product_id
      WHERE so.tenant_id = ? AND so.biz_date = CURDATE()
      GROUP BY p.id
      ORDER BY qty DESC
      LIMIT 10'
);
$st->execute([$tenantId]);
$productsRank = $st->fetchAll();

// ---- 7) 今日分省汇总 ----
$st = $c->prepare(
    'SELECT s.province,
            COALESCE(SUM(so.total_qty),0) AS qty,
            COALESCE(SUM(so.total_amount),0) AS amount
       FROM sale_order so
       JOIN store s ON s.id = so.store_id
      WHERE so.tenant_id = ? AND so.biz_date = CURDATE()
      GROUP BY s.province'
);
$st->execute([$tenantId]);
$provinceDist = $st->fetchAll();

// ---- 输出 JSON ----
header('Content-Type: application/json; charset=utf-8');
echo json_encode([
    'code' => 0,
    'data' => [
        'totals' => [
            'today_qty'    => (int)$today['qty'],
            'today_amount' => (float)$today['amount'],
            'today_orders' => (int)$today['cnt'],
            'store_count'  => $storeCount,
        ],
        'last_order_id' => $lastOrderId,
        'recent'        => $recent,
        'stores_rank'   => $storesRank,
        'products_rank' => $productsRank,
        'province_dist' => $provinceDist,
    ],
], JSON_UNESCAPED_UNICODE);

