<?php
/**
 * 博翔零售快速报销售系统
 * 文件：ocr_sale_submit.php
 * 博翔软件 · 2026
 *
 * OCR 报销售：确认草稿 → 自动建档（SKU 不存在时，优先查 ERP、否则用 OCR 字段）→ 生成销售单 → 推送 ERP。
 */
require_once __DIR__ . '/../lib/cors.php';
apply_cors();
require_once __DIR__ . '/../lib/db.php';
require_once __DIR__ . '/../lib/response.php';
require_once __DIR__ . '/../lib/auth.php';
require_once __DIR__ . '/../lib/barcode.php';
require_once __DIR__ . '/../lib/sale_service.php';
require_once __DIR__ . '/../lib/erp.php';
require_once __DIR__ . '/../lib/notify.php';

$token = $_SERVER['HTTP_AUTHORIZATION'] ?? '';
if (strpos($token, 'Bearer ') === 0) { $token = substr($token, 7); }
$auth = verify_token($token);
if (!$auth || $auth['aud'] !== 'store') {
    json_err('未登录', 401);
}

$input = json_decode(file_get_contents('php://input'), true);
$requestId = trim((string)($input['request_id'] ?? ''));
$barcode = trim((string)($input['barcode'] ?? ''));
$name = trim((string)($input['name'] ?? ''));
$color = trim((string)($input['color'] ?? ''));
$size = trim((string)($input['size'] ?? ''));
$retailPrice = (float)($input['retail_price'] ?? 0);
$qty = max(1, (int)($input['qty'] ?? 1));
if ($requestId === '' || $barcode === '' || $name === '') {
    json_err('条码和款名必填');
}

// 自动建档（SKU 不存在时）
$sku = find_sku_by_barcode($auth['tenant_id'], $barcode);
if (!$sku) {
    // 优先尝试从 ERP 按条码查询商品资料
    $erpProduct = erp_query_product($auth['tenant_id'], $barcode);
    if ($erpProduct && $erpProduct['name'] !== '') {
        $name = $erpProduct['name'];
        if ($erpProduct['color'] !== '') { $color = $erpProduct['color']; }
        if ($erpProduct['size'] !== '') { $size = $erpProduct['size']; }
        if ($erpProduct['retail_price'] > 0) { $retailPrice = $erpProduct['retail_price']; }
        $productCode = $erpProduct['code'] !== '' ? substr($erpProduct['code'], 0, 60) : substr('AUTO' . date('Ymd') . mt_rand(10000, 99999), 0, 60);
    } else {
        $productCode = substr('AUTO' . date('Ymd') . mt_rand(10000, 99999), 0, 60);
    }

    $pdo = db();
    $pdo->beginTransaction();
    try {
        $pdo->prepare('INSERT INTO product (tenant_id, code, name, retail_price) VALUES (?,?,?,?)')
            ->execute([$auth['tenant_id'], $productCode, $name, $retailPrice]);
        $productId = (int)$pdo->lastInsertId();
        $pdo->prepare('INSERT INTO product_sku (tenant_id, product_id, color_name, size_name, sku_code, barcode) VALUES (?,?,?,?,?,?)')
            ->execute([$auth['tenant_id'], $productId, $color, $size, $productCode.'-'.$color.'-'.$size, $barcode]);
        $pdo->commit();
    } catch (Exception $e) {
        if ($pdo->inTransaction()) { $pdo->rollBack(); }
        json_err('自动建档失败：' . $e->getMessage(), 500);
    }
}

try {
    $res = submit_sale_order($auth['tenant_id'], $auth['store_id'], $requestId, [['barcode' => $barcode, 'qty' => $qty]], [], 'ocr');
    erp_push_sale_order($auth['tenant_id'], (int)$res['id']);
    notify_check_low_balance($auth['tenant_id']);
    json_ok($res);
} catch (RuntimeException $e) {
    json_err($e->getMessage(), 400);
} catch (Exception $e) {
    json_err('提交失败：' . $e->getMessage(), 500);
}

