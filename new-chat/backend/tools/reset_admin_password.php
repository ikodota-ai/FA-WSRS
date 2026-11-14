<?php
/**
 * 博翔零售快速报销售系统
 * 文件：reset_admin_password.php
 * 博翔软件 · 2026
 */
// 设置批发商后台登录密码（bcrypt）
// 用法：php backend/tools/reset_admin_password.php <username> <new_password>
require_once __DIR__ . '/../lib/db.php';

if ($argc < 3) {
    fwrite(STDERR, "usage: php reset_admin_password.php <username> <new_password>\n");
    exit(2);
}
$username = $argv[1];
$pass = $argv[2];
$hash = password_hash($pass, PASSWORD_DEFAULT);
$st = db()->prepare("UPDATE user SET password_hash = ? WHERE username = ? AND role = 'tenant'");
$st->execute([$hash, $username]);
echo "updated " . $st->rowCount() . " row(s). hash={$hash}\n";


