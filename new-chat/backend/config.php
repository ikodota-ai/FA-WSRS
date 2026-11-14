<?php
/**
 * 博翔零售快速报销售系统
 * 文件：config.php
 * 博翔软件 · 2026
 */
return [
    'db' => [
        'host' => '127.0.0.1', 'port' => 3306, 'name' => 'saas', 'user' => 'root', 'pass' => '', 'charset' => 'utf8mb4',
    ],
    'token_secret' => 'change-me-in-production',

    // 百度 OCR（拍吊牌建档）
    'ocr' => ['enabled' => false, 'api_key' => '', 'secret_key' => ''],

    // 通知（公众号模板消息 + 阿里云短信）
    'notify' => [
        'enabled' => false,
        'wechat' => ['appid' => '', 'secret' => '', 'low_balance_tpl' => '', 'recharge_tpl' => ''],
        'aliyun' => ['access_key_id' => '', 'access_key_secret' => '', 'sign_name' => '', 'low_balance_code' => '', 'recharge_code' => ''],
    ],

    // 微信支付（Native 扫码支付，APIv3）
    // merchant_private_key / platform_public_key 支持直接填 PEM 内容，或填 PEM 文件绝对路径。
    'wechatpay' => [
        'enabled' => false,
        'mchid' => '',
        'appid' => '',
        'apiv3_key' => '',            // APIv3 密钥（32 位）
        'merchant_serial_no' => '',   // 商户证书序列号
        'merchant_private_key' => '', // 商户 API 私钥 apiclient_key.pem
        'platform_public_key' => '',  // 微信支付平台公钥
        'notify_url' => 'https://dp.lanaoboxiang.com/pay/wechat_notify.php',
    ],
];
