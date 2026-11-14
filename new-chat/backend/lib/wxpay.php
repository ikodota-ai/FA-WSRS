<?php
/**
 * 博翔零售快速报销售系统
 * 文件：wxpay.php
 * 博翔软件 · 2026
 *
 * 微信支付 APIv3 · Native 扫码支付。
 * 依赖 openssl 扩展。商户凭证在 config.php 的 wechatpay 段配置。
 */
require_once __DIR__ . '/db.php';

function wxpay_config(): array {
    $cfg = require __DIR__ . '/../config.php';
    return $cfg['wechatpay'] ?? [];
}

/** 加载 PEM：支持直接传 PEM 内容或传文件路径 */
function wxpay_load_key(string $keyOrPath): string {
    if (strpos($keyOrPath, '-----BEGIN') !== false) {
        return $keyOrPath;
    }
    if (is_file($keyOrPath)) {
        return file_get_contents($keyOrPath);
    }
    return $keyOrPath;
}

/** 用商户私钥对 message 做 RSA-SHA256 签名（返回 base64） */
function wxpay_sign(string $message, string $privateKeyPem): string {
    $keyRes = openssl_pkey_get_private(wxpay_load_key($privateKeyPem));
    if ($keyRes === false) {
        throw new RuntimeException('商户私钥无效');
    }
    $signature = '';
    if (!openssl_sign($message, $signature, $keyRes, OPENSSL_ALGO_SHA256)) {
        throw new RuntimeException('微信签名失败');
    }
    return base64_encode($signature);
}

/** Native 下单，返回二维码 code_url */
function wxpay_native_create(string $orderNo, string $description, int $amountFen): string {
    $cfg = wxpay_config();
    $body = json_encode([
        'appid' => $cfg['appid'],
        'mchid' => $cfg['mchid'],
        'description' => $description,
        'out_trade_no' => $orderNo,
        'notify_url' => $cfg['notify_url'],
        'amount' => ['total' => $amountFen, 'currency' => 'CNY'],
    ], JSON_UNESCAPED_UNICODE);

    $timestamp = (string)time();
    $nonce = bin2hex(random_bytes(16));
    $message = $timestamp . "\n" . $nonce . "\n" . $body . "\n";
    $signature = wxpay_sign($message, $cfg['merchant_private_key']);
    $auth = 'WECHATPAY2-SHA256-RSA2048 mchid="' . $cfg['mchid'] . '",nonce_str="' . $nonce . '",timestamp="' . $timestamp . '",serial_no="' . $cfg['merchant_serial_no'] . '",signature="' . $signature . '"';

    $ch = curl_init('https://api.mch.weixin.qq.com/v3/pay/transactions/native');
    curl_setopt_array($ch, [
        CURLOPT_RETURNTRANSFER => true,
        CURLOPT_POST => true,
        CURLOPT_POSTFIELDS => $body,
        CURLOPT_HTTPHEADER => ['Authorization: ' . $auth, 'Content-Type: application/json', 'Accept: application/json', 'User-Agent: boxiang'],
        CURLOPT_TIMEOUT => 15,
    ]);
    $res = curl_exec($ch);
    $err = curl_error($ch);
    curl_close($ch);
    if ($res === false) {
        throw new RuntimeException('微信下单失败：' . $err);
    }
    $j = json_decode($res, true);
    if (!is_array($j) || empty($j['code_url'])) {
        throw new RuntimeException('微信下单失败：' . ($j['message'] ?? json_encode($j, JSON_UNESCAPED_UNICODE)));
    }
    return (string)$j['code_url'];
}

/** 验证微信回调签名并 AES-256-GCM 解密，返回支付结果数组 */
function wxpay_verify_notify(array $headers, string $body): array {
    $cfg = wxpay_config();
    $get = function (string $k) use ($headers) {
        foreach ($headers as $hk => $hv) {
            if (strtolower((string)$hk) === strtolower($k)) {
                return (string)$hv;
            }
        }
        return '';
    };
    $timestamp = $get('Wechatpay-Timestamp');
    $nonce = $get('Wechatpay-Nonce');
    $signature = $get('Wechatpay-Signature');
    $message = $timestamp . "\n" . $nonce . "\n" . $body . "\n";

    $pub = openssl_pkey_get_public(wxpay_load_key($cfg['platform_public_key']));
    if ($pub === false) {
        throw new RuntimeException('微信平台公钥无效');
    }
    if (openssl_verify($message, base64_decode($signature), $pub, OPENSSL_ALGO_SHA256) !== 1) {
        throw new RuntimeException('微信回调签名校验失败');
    }

    $j = json_decode($body, true);
    if (!is_array($j) || empty($j['resource'])) {
        throw new RuntimeException('回调结构异常');
    }
    $r = $j['resource'];
    $cipher = base64_decode((string)$r['ciphertext']);
    $tag = substr($cipher, -16);
    $cipher = substr($cipher, 0, -16);
    $plain = openssl_decrypt($cipher, 'aes-256-gcm', $cfg['apiv3_key'], OPENSSL_RAW_DATA, (string)$r['nonce'], $tag, (string)$r['associated_data']);
    if ($plain === false) {
        throw new RuntimeException('回调解密失败');
    }
    $data = json_decode($plain, true);
    if (!is_array($data)) {
        throw new RuntimeException('解密结果非 JSON');
    }
    return $data;
}
