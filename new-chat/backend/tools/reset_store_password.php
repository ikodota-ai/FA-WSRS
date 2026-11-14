<?php
/**
 * 博翔零售快速报销售系统
 * 文件：reset_store_password.php
 * 博翔软件 · 2026
 */
// 设置门店登录密码（bcrypt）
// 用法：php backend/tools/reset_store_password.php <store_code> <new_password>
require_once __DIR__ . '/../lib/db.php';

if ($argc < 3) {
    fwrite(STDERR, "usage: php reset_store_password.php <store_code> <new_password>\n");
    exit(2);
}

$code = $argv[1];
$pass = $argv[2];
$hash = password_hash($pass, PASSWORD_DEFAULT);
$st = db()->prepare('UPDATE store SET login_password = ? WHERE tenant_id = 1 AND code = ?');
$st->execute([$hash, $code]);
echo "updated " . $st->rowCount() . " row(s). hash={$hash}\n";


