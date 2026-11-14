<?php
/**
 * 博翔零售快速报销售系统
 * 文件：salesperson_save.php
 * 博翔软件 · 2026
 *
 * 营业员管理：添加 / 停用 / 启用（停用=软删除，保留历史数据关联）。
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

$input = json_decode(file_get_contents('php://input'), true);
$action = (string)($input['action'] ?? '');
$name = trim((string)($input['name'] ?? ''));
$id = (int)($input['id'] ?? 0);

if ($action === 'add') {
    if ($name === '') {
        json_err('请输入营业员姓名');
    }
    db()->prepare('INSERT INTO salesperson (store_id, name, is_default, status) VALUES (?,?,0,1)')->execute([$auth['store_id'], $name]);
    json_ok(['id' => (int)db()->lastInsertId()]);
}

if ($id <= 0 || !in_array($action, ['disable', 'enable'], true)) {
    json_err('参数错误');
}
$newStatus = $action === 'disable' ? 0 : 1;
db()->prepare('UPDATE salesperson SET status = ? WHERE id = ? AND store_id = ?')->execute([$newStatus, $id, $auth['store_id']]);
json_ok(['id' => $id, 'status' => $newStatus]);
