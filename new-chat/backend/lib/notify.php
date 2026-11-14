<?php
/**
 * 博翔零售快速报销售系统
 * 文件：notify.php
 * 博翔软件 · 2026
 *
 * 通知模块：公众号模板消息 + 阿里云短信。
 * 所有方法“尽力而为”，失败仅记日志，不影响业务主流程。
 */
require_once __DIR__ . '/db.php';

/** 读取通知配置 */
function notify_config(): array {
    $cfg = require __DIR__ . '/../config.php';
    return $cfg['notify'] ?? ['enabled' => false];
}

/** 写通知日志 */
function notify_log(int $tenantId, string $scene, string $channel, string $status, string $detail = ''): void {
    db()->prepare('INSERT INTO notify_log (tenant_id, scene, channel, status, detail) VALUES (?,?,?,?,?)')
        ->execute([$tenantId, $scene, $channel, $status, substr($detail, 0, 1000)]);
}

/** GET JSON（微信 token 用） */
function notify_http_get(string $url): array {
    $ch = curl_init($url);
    curl_setopt_array($ch, [CURLOPT_RETURNTRANSFER => true, CURLOPT_TIMEOUT => 10]);
    $res = curl_exec($ch);
    $err = curl_error($ch);
    curl_close($ch);
    if ($res === false) { throw new RuntimeException('请求失败：' . $err); }
    $j = json_decode($res, true);
    return is_array($j) ? $j : [];
}

/** POST JSON */
function notify_http_post(string $url, array $data): array {
    $ch = curl_init($url);
    curl_setopt_array($ch, [
        CURLOPT_RETURNTRANSFER => true,
        CURLOPT_POST => true,
        CURLOPT_POSTFIELDS => json_encode($data, JSON_UNESCAPED_UNICODE),
        CURLOPT_HTTPHEADER => ['Content-Type: application/json'],
        CURLOPT_TIMEOUT => 10,
    ]);
    $res = curl_exec($ch);
    $err = curl_error($ch);
    curl_close($ch);
    if ($res === false) { throw new RuntimeException('请求失败：' . $err); }
    $j = json_decode($res, true);
    return is_array($j) ? $j : [];
}

/** 微信公众平台 access_token */
function wechat_access_token(string $appid, string $secret): string {
    $url = 'https://api.weixin.qq.com/cgi-bin/token?grant_type=client_credential&appid=' . rawurlencode($appid) . '&secret=' . rawurlencode($secret);
    $j = notify_http_get($url);
    if (empty($j['access_token'])) {
        throw new RuntimeException('获取微信 access_token 失败：' . ($j['errmsg'] ?? '未知错误'));
    }
    return (string)$j['access_token'];
}

/** 发送公众号模板消息 */
function wechat_send_template(string $token, string $openid, string $templateId, array $data, string $url = ''): array {
    $payload = ['touser' => $openid, 'template_id' => $templateId, 'data' => $data];
    if ($url !== '') { $payload['url'] = $url; }
    return notify_http_post('https://api.weixin.qq.com/cgi-bin/message/template/send?access_token=' . rawurlencode($token), $payload);
}

/** 阿里云短信（RPC + HMAC-SHA1 签名） */
function aliyun_send_sms(string $accessKeyId, string $accessKeySecret, string $signName, string $templateCode, string $phone, array $params): array {
    $common = [
        'Action' => 'SendSms',
        'Version' => '2017-05-25',
        'Format' => 'JSON',
        'AccessKeyId' => $accessKeyId,
        'SignatureMethod' => 'HMAC-SHA1',
        'SignatureVersion' => '1.0',
        'Timestamp' => gmdate('Y-m-d\TH:i:s\Z'),
        'SignatureNonce' => bin2hex(random_bytes(8)),
        'RegionId' => 'cn-hangzhou',
        'PhoneNumbers' => $phone,
        'SignName' => $signName,
        'TemplateCode' => $templateCode,
        'TemplateParam' => json_encode($params, JSON_UNESCAPED_UNICODE),
    ];
    ksort($common);
    $canonical = '';
    foreach ($common as $k => $v) {
        $canonical .= rawurlencode($k) . '=' . rawurlencode((string)$v) . '&';
    }
    $canonical = rtrim($canonical, '&');
    $stringToSign = 'POST&%2F&' . rawurlencode($canonical);
    $signature = base64_encode(hash_hmac('sha1', $stringToSign, $accessKeySecret . '&', true));
    $common['Signature'] = $signature;
    $url = 'https://dysmsapi.aliyuncs.com/?' . http_build_query($common);
    $ch = curl_init($url);
    curl_setopt_array($ch, [CURLOPT_RETURNTRANSFER => true, CURLOPT_TIMEOUT => 10]);
    $res = curl_exec($ch);
    $err = curl_error($ch);
    curl_close($ch);
    if ($res === false) { throw new RuntimeException('短信请求失败：' . $err); }
    $j = json_decode($res, true);
    return is_array($j) ? $j : [];
}

/** 发送通知（按商户的 openid/phone 分发到公众号与短信） */
function notify_send(int $tenantId, string $scene, array $params = []): void {
    $cfg = notify_config();
    if (empty($cfg['enabled'])) {
        return;
    }
    $st = db()->prepare('SELECT notify_openid, notify_phone FROM tenant WHERE id = ?');
    $st->execute([$tenantId]);
    $t = $st->fetch();
    if (!$t) {
        return;
    }
    $openid = trim((string)($t['notify_openid'] ?? ''));
    $phone = trim((string)($t['notify_phone'] ?? ''));

    if ($scene === 'low_balance') {
        $tpl = $cfg['wechat']['low_balance_tpl'] ?? '';
        $smsCode = $cfg['aliyun']['low_balance_code'] ?? '';
        $data = ['first' => ['value' => '您的报销售额度即将用完'], 'keyword1' => ['value' => (string)($params['balance'] ?? '')], 'remark' => ['value' => '请及时充值']];
    } elseif ($scene === 'recharge') {
        $tpl = $cfg['wechat']['recharge_tpl'] ?? '';
        $smsCode = $cfg['aliyun']['recharge_code'] ?? '';
        $data = ['first' => ['value' => '充值成功'], 'keyword1' => ['value' => (string)($params['items'] ?? '')], 'remark' => ['value' => '感谢您的使用']];
    } else {
        return;
    }

    if ($openid !== '' && $tpl !== '' && !empty($cfg['wechat']['appid'])) {
        try {
            $tok = wechat_access_token($cfg['wechat']['appid'], $cfg['wechat']['secret']);
            $r = wechat_send_template($tok, $openid, $tpl, $data);
            notify_log($tenantId, $scene, 'wechat', ((int)($r['errcode'] ?? 0) === 0) ? 'success' : 'fail', json_encode($r, JSON_UNESCAPED_UNICODE));
        } catch (Exception $e) {
            notify_log($tenantId, $scene, 'wechat', 'error', $e->getMessage());
        }
    }

    if ($phone !== '' && $smsCode !== '' && !empty($cfg['aliyun']['access_key_id'])) {
        try {
            $r = aliyun_send_sms($cfg['aliyun']['access_key_id'], $cfg['aliyun']['access_key_secret'], $cfg['aliyun']['sign_name'], $smsCode, $phone, $params);
            notify_log($tenantId, $scene, 'sms', (($r['Code'] ?? '') === 'OK') ? 'success' : 'fail', json_encode($r, JSON_UNESCAPED_UNICODE));
        } catch (Exception $e) {
            notify_log($tenantId, $scene, 'sms', 'error', $e->getMessage());
        }
    }
}

/** 余额不足检查：余额 <= 提醒阈值时触发通知 */
function notify_check_low_balance(int $tenantId): void {
    $st = db()->prepare('SELECT balance_items, low_threshold FROM tenant_account WHERE tenant_id = ?');
    $st->execute([$tenantId]);
    $a = $st->fetch();
    if ($a && (int)$a['balance_items'] <= (int)$a['low_threshold']) {
        notify_send($tenantId, 'low_balance', ['balance' => (int)$a['balance_items']]);
    }
}
