<?php
/**
 * 博翔零售快速报销售系统
 * 文件：wechat_notify.php（微信支付回调）
 * 博翔软件 · 2026
 *
 * 验签 + 解密 + 到账。成功必须返回 200 {"code":"SUCCESS"}。
 */
require_once __DIR__ . '/../lib/db.php';
require_once __DIR__ . '/../lib/wxpay.php';
require_once __DIR__ . '/../lib/recharge.php';

$body = file_get_contents('php://input');
// 从 $_SERVER 还原 HTTP 请求头（兼容 getallheaders 缺失的环境）
$headers = [];
foreach ($_SERVER as $k => $v) {
    if (strpos($k, 'HTTP_') === 0) {
        $name = strtolower(str_replace('_', '-', substr($k, 5)));
        $headers[$name] = $v;
    }
}

try {
    $data = wxpay_verify_notify($headers, $body);
    if (($data['trade_state'] ?? '') === 'SUCCESS') {
        recharge_mark_paid((string)$data['out_trade_no'], (string)$data['transaction_id']);
    }
    http_response_code(200);
    header('Content-Type: application/json; charset=utf-8');
    echo json_encode(['code' => 'SUCCESS', 'message' => '成功']);
} catch (Exception $e) {
    http_response_code(500);
    header('Content-Type: application/json; charset=utf-8');
    echo json_encode(['code' => 'FAIL', 'message' => $e->getMessage()]);
}
