<?php
/**
 * 博翔零售快速报销售系统
 * 文件：salesperson_list.php
 * 博翔软件 · 2026
 *
 * 查询本店营业员（含停用状态）。
 */
require_once __DIR__ . '/../lib/cors.php';
apply_cors();
require_once __DIR__ . '/../lib/db.php';
require_once __DIR__ . '/../lib/response.php';
require_once __DIR__ . '/../lib/auth.php';

$token = $_SERVER['HTTP_AUTHORIZATION'] ?? '';
if (strpos($token, 'Bearer ') === 0) { $token = substr($token, 7); }
$auth = verify_token($token);
if (!$auth || $auth['aud'] !== 'store') {
    json_err('未登录', 401);
}

$st = db()->prepare('SELECT id, name, is_default, status FROM salesperson WHERE store_id = ? ORDER BY is_default DESC, id ASC');
$st->execute([$auth['store_id']]);
json_ok($st->fetchAll());
