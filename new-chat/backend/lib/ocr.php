<?php
/**
 * 博翔零售快速报销售系统
 * 文件：ocr.php
 * 博翔软件 · 2026
 */
// 百度 OCR 客户端 + 吊牌解析（拍吊牌建档用）
function http_post_json(string $url, array $data = []): array {
    $ch = curl_init($url);
    curl_setopt_array($ch, [
        CURLOPT_RETURNTRANSFER => true,
        CURLOPT_POST => true,
        CURLOPT_POSTFIELDS => $data ? json_encode($data) : '',
        CURLOPT_HTTPHEADER => ['Content-Type: application/json'],
        CURLOPT_TIMEOUT => 15,
    ]);
    $res = curl_exec($ch);
    if ($res === false) {
        $err = curl_error($ch);
        curl_close($ch);
        throw new RuntimeException('OCR 请求失败：' . $err);
    }
    curl_close($ch);
    $j = json_decode($res, true);
    return is_array($j) ? $j : [];
}

function baidu_access_token(string $apiKey, string $secretKey): string {
    $url = 'https://aip.baidubce.com/oauth/2.0/token?grant_type=client_credentials&client_id=' . rawurlencode($apiKey) . '&client_secret=' . rawurlencode($secretKey);
    $j = http_post_json($url);
    if (empty($j['access_token'])) {
        throw new RuntimeException('获取百度 OCR token 失败：' . ($j['error_description'] ?? '未知错误'));
    }
    return (string)$j['access_token'];
}

function baidu_ocr_general_basic(string $token, string $imageBase64): string {
    $url = 'https://aip.baidubce.com/rest/2.0/ocr/v1/general_basic?access_token=' . rawurlencode($token);
    $j = http_post_json($url, ['image' => $imageBase64]);
    if (!empty($j['error_code'])) {
        throw new RuntimeException('百度 OCR 错误：' . ($j['error_msg'] ?? (string)$j['error_code']));
    }
    $words = [];
    foreach (($j['words_result'] ?? []) as $w) {
        $words[] = (string)($w['words'] ?? '');
    }
    return implode("\n", $words);
}

function ocr_config(): array {
    $cfg = require __DIR__ . '/../config.php';
    return $cfg['ocr'] ?? ['enabled' => false, 'api_key' => '', 'secret_key' => ''];
}

function parse_hangtag(string $text): array {
    $lines = array_values(array_filter(array_map('trim', explode("\n", $text)), function ($s) { return $s !== ''; }));
    $joined = str_replace(' ', '', $text);

    // 条码：最长的纯数字串（>=6 位）
    $barcode = '';
    if (preg_match_all('/\d{6,}/', $joined, $m)) {
        usort($m[0], function ($a, $b) { return strlen($b) - strlen($a); });
        $barcode = $m[0][0];
    }

    // 吊牌价
    $price = '';
    if (preg_match('/[¥￥]\s*(\d+(?:\.\d{1,2})?)/', $text, $pm)) {
        $price = $pm[1];
    }

    // 颜色
    $colors = ['藏青','藏蓝','米白','咖啡','卡其','军绿','墨绿','浅灰','深灰','中灰','灰色','粉色','黄色','紫色','绿色','蓝色','白色','黑色','红色','棕','咖','灰','粉','黄','紫','绿','蓝','白','黑','红'];
    $color = '';
    foreach ($colors as $c) {
        if (strpos($text, $c) !== false) { $color = $c; break; }
    }

    // 尺码
    $size = '';
    if (preg_match('/\b(XXXL|XXL|XL|M|L|S)\b/i', $text, $sm)) {
        $size = strtoupper($sm[1]);
    } elseif (preg_match('/\b(3[5-9]|4[0-5])\b/', $joined, $sm2)) {
        $size = $sm2[1];
    } elseif (strpos($text, '均码') !== false) {
        $size = '均码';
    }

    // 品名：不含价格/条码的最长中文行
    $name = '';
    foreach ($lines as $l) {
        $c = preg_replace('/[¥￥]\d+(\.\d+)?/', '', $l);
        $c = preg_replace('/\d{6,}/', '', $c);
        $c = trim($c);
        if ($c !== '' && preg_match('/[\x{4e00}-\x{9fa5}]/u', $c) && strlen($c) > strlen($name)) {
            $name = $c;
        }
    }

    return ['barcode' => $barcode, 'name' => $name, 'color' => $color, 'size' => $size, 'retail_price' => $price, 'raw_text' => $text];
}


