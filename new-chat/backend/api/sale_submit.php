<?php
/**
 * 博翔零售快速报销售系统
 * 文件：sale_submit.php
 * 博翔软件 · 2026
 */
// 扫码报销售
require_once __DIR__ . '/../lib/cors.php';
apply_cors();
require_once __DIR__ . '/../lib/db.php';
require_once __DIR__ . '/../lib/response.php';
require_once __DIR__ . '/../lib/auth.php';
require_once __DIR__ . '/../lib/sale_service.php';
require_once __DIR__ . '/../lib/erp.php';
require_once __DIR__ . '/../lib/notify.php';

function bearer_token(): string {
    $token = $_SERVER['HTTP_AUTHORIZATION'] ?? '';
    if (strpos($token, 'Bearer ') === 0) {
        return substr($token, 7);
    }
    return $token;
}

$auth = verify_token(bearer_token());
if (!$auth || $auth['aud'] !== 'store') {
    json_err('未登录或登录已过期', 401);
}

$input = json_decode(file_get_contents('php://input'), true);
$requestId = trim((string)($input['request_id'] ?? ''));
$items = $input['items'] ?? [];
$salespersonIds = $input['salesperson_ids'] ?? [];
if ($requestId === '') {
    json_err('缺少 request_id（幂等键）');
}
if (empty($items)) {
    json_err('单据不能为空');
}

try {
    $res = submit_sale_order($auth['tenant_id'], $auth['store_id'], $requestId, $items, $salespersonIds, 'scan');
    erp_push_sale_order($auth['tenant_id'], (int)$res['id']);
    notify_check_low_balance($auth['tenant_id']);
    json_ok($res);
} catch (RuntimeException $e) {
    json_err($e->getMessage(), 400);
} catch (Exception $e) {
    json_err('提交失败：' . $e->getMessage(), 500);
}




