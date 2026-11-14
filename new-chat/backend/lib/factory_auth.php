<?php
/**
 * 博翔零售快速报销售系统
 * 文件：factory_auth.php
 * 博翔软件 · 2026
 *
 * 厂家端鉴权：factory 角色登录 + 会话 + CSRF；数据范围=名下批发商（tenant.factory_id）。
 */
require_once __DIR__ . '/db.php';

function factory_user_login(string $username, string $password): ?array {
    $st = db()->prepare("SELECT id, factory_id, username, password_hash, failed_attempts, locked_until FROM user WHERE username = ? AND role = 'factory' AND status = 1 LIMIT 1");
    $st->execute([$username]);
    $row = $st->fetch();
    if (!$row || !password_verify($password, $row['password_hash'])) {
        return null;
    }
    return $row;
}

function factory_start(): void {
    if (session_status() === PHP_SESSION_NONE) {
        session_start();
    }
}

function factory_require_login(): void {
    factory_start();
    if (empty($_SESSION['factory_user'])) {
        header('Location: /factory/login.php');
        exit;
    }
}

function factory_id(): int {
    return (int)($_SESSION['factory_user']['factory_id'] ?? 0);
}

function factory_csrf_token(): string {
    factory_start();
    if (empty($_SESSION['factory_csrf'])) {
        $_SESSION['factory_csrf'] = bin2hex(random_bytes(16));
    }
    return $_SESSION['factory_csrf'];
}

function factory_csrf_field(): string {
    return '<input type="hidden" name="csrf" value="' . htmlspecialchars(factory_csrf_token(), ENT_QUOTES) . '">';
}

function factory_csrf_check(): void {
    factory_start();
    $sent = (string)($_POST['csrf'] ?? '');
    if (!hash_equals((string)($_SESSION['factory_csrf'] ?? ''), $sent)) {
        http_response_code(403);
        exit('CSRF 校验失败，请返回重试');
    }
}

/** 供 factory 下的 JSON 接口使用：未登录返回 JSON 401 */
function factory_require_login_api(): void {
    factory_start();
    if (empty($_SESSION['factory_user'])) {
        header('Content-Type: application/json; charset=utf-8');
        echo json_encode(['code' => 401, 'msg' => '未登录'], JSON_UNESCAPED_UNICODE);
        exit;
    }
}
