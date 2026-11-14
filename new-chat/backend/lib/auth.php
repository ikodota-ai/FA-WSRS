<?php
/**
 * 博翔零售快速报销售系统
 * 文件：auth.php
 * 博翔软件 · 2026
 */
// 门店密码验证 + HMAC token 签发/校验（aud：store=门店端，tenant=批发商后台）
require_once __DIR__ . '/db.php';

function verify_store_password(int $tenantId, string $storeCode, string $password): ?array {
    $st = db()->prepare(
        'SELECT id, tenant_id, name, login_password FROM store WHERE tenant_id = ? AND code = ? AND status = 1 LIMIT 1'
    );
    $st->execute([$tenantId, $storeCode]);
    $row = $st->fetch();
    if (!$row || !password_verify($password, $row['login_password'])) {
        return null;
    }
    return $row;
}

function make_token(int $storeId, int $tenantId, string $aud): string {
    $cfg = require __DIR__ . '/../config.php';
    $payload = $storeId . ':' . $tenantId . ':' . $aud . ':' . (time() + 86400);
    $sig = hash_hmac('sha256', $payload, $cfg['token_secret']);
    return base64_encode($payload . ':' . $sig);
}

function issue_store_token(int $storeId, int $tenantId): string {
    return make_token($storeId, $tenantId, 'store');
}

function issue_tenant_token(int $tenantId): string {
    return make_token(0, $tenantId, 'tenant');
}

function verify_token(string $token): ?array {
    $cfg = require __DIR__ . '/../config.php';
    $raw = base64_decode($token, true);
    if ($raw === false || substr_count($raw, ':') !== 4) {
        return null;
    }
    [$storeId, $tenantId, $aud, $exp, $sig] = explode(':', $raw);
    $check = hash_hmac('sha256', "{$storeId}:{$tenantId}:{$aud}:{$exp}", $cfg['token_secret']);
    if (!hash_equals($check, $sig)) {
        return null;
    }
    if ((int)$exp < time()) {
        return null;
    }
    return ['store_id' => (int)$storeId, 'tenant_id' => (int)$tenantId, 'aud' => $aud];
}


