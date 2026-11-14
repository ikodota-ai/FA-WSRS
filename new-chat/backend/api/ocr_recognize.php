<?php
/**
 * 博翔零售快速报销售系统
 * 文件：ocr_recognize.php
 * 博翔软件 · 2026
 */
// OCR 拍吊牌：识别返回草稿（不落库）
require_once __DIR__ . '/../lib/cors.php';
apply_cors();
require_once __DIR__ . '/../lib/db.php';
require_once __DIR__ . '/../lib/response.php';
require_once __DIR__ . '/../lib/auth.php';
require_once __DIR__ . '/../lib/ocr.php';

$token = $_SERVER['HTTP_AUTHORIZATION'] ?? '';
if (strpos($token, 'Bearer ') === 0) { $token = substr($token, 7); }
$auth = verify_token($token);
if (!$auth || $auth['aud'] !== 'store') {
    json_err('未登录', 401);
}

$cfg = ocr_config();
if (empty($cfg['enabled']) || empty($cfg['api_key']) || empty($cfg['secret_key'])) {
    json_err('后台未配置百度 OCR，请先开通并配置');
}

$imageBase64 = '';
if (!empty($_FILES['file']['tmp_name'])) {
    $imageBase64 = base64_encode(file_get_contents($_FILES['file']['tmp_name']));
} else {
    $input = json_decode(file_get_contents('php://input'), true);
    $imageBase64 = (string)($input['image_base64'] ?? '');
}
if ($imageBase64 === '') {
    json_err('缺少图片');
}

try {
    $tokenStr = baidu_access_token($cfg['api_key'], $cfg['secret_key']);
    $text = baidu_ocr_general_basic($tokenStr, $imageBase64);
    json_ok(parse_hangtag($text));
} catch (Exception $e) {
    json_err('OCR 识别失败：' . $e->getMessage(), 500);
}


