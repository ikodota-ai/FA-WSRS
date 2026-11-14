<?php
/**
 * 博翔零售快速报销售系统
 * 文件：admin_auth.php
 * 博翔软件 · 2026
 */
// 批发商后台鉴权（PHP Session）+ CSRF
require_once __DIR__ . '/db.php';

function tenant_user_login(string $username, string $password): ?array {
    $st = db()->prepare('SELECT id, tenant_id, username, password_hash, role FROM user WHERE username = ? AND role = ? AND status = 1 LIMIT 1');
    $st->execute([$username, 'tenant']);
    $row = $st->fetch();
    if (!$row || !password_verify($password, $row['password_hash'])) {
        return null;
    }
    return $row;
}

function admin_start(): void {
    if (session_status() === PHP_SESSION_NONE) {
        session_start();
    }
}

function admin_require_login(): void {
    admin_start();
    if (empty($_SESSION['admin_user'])) {
        header('Location: /admin/login.php');
        exit;
    }
}

function admin_tenant_id(): int {
    return (int)$_SESSION['admin_user']['tenant_id'];
}

function csrf_token(): string {
    admin_start();
    if (empty($_SESSION['csrf'])) {
        $_SESSION['csrf'] = bin2hex(random_bytes(16));
    }
    return $_SESSION['csrf'];
}

function csrf_field(): string {
    return '<input type="hidden" name="csrf" value="' . htmlspecialchars(csrf_token(), ENT_QUOTES) . '">';
}

function csrf_check(): void {
    admin_start();
    $sent = (string)($_POST['csrf'] ?? '');
    if (!hash_equals((string)($_SESSION['csrf'] ?? ''), $sent)) {
        http_response_code(403);
        exit('CSRF 校验失败，请返回重试');
    }
}



/**
 * 供 admin 下的 JSON 接口使用：未登录返回 JSON 401，而非 302 跳转。
 */
function admin_require_login_api(): void {
    admin_start();
    if (empty($_SESSION['admin_user'])) {
        header('Content-Type: application/json; charset=utf-8');
        echo json_encode(['code' => 401, 'msg' => '未登录'], JSON_UNESCAPED_UNICODE);
        exit;
    }
}
