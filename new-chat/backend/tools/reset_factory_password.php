<?php
/**
 * 博翔零售快速报销售系统
 * 文件：reset_factory_password.php
 * 博翔软件 · 2026
 *
 * 设置厂家端登录密码。
 * 用法：php backend/tools/reset_factory_password.php <username> <new_password>
 */
require_once __DIR__ . '/../lib/db.php';
if ($argc < 3) {
    fwrite(STDERR, "usage: php reset_factory_password.php <username> <new_password>\n");
    exit(2);
}
$hash = password_hash($argv[2], PASSWORD_DEFAULT);
$st = db()->prepare("UPDATE user SET password_hash = ? WHERE username = ? AND role = 'factory'");
$st->execute([$hash, $argv[1]]);
echo "updated " . $st->rowCount() . " row(s). hash={$hash}\n";
