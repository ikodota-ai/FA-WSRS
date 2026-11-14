<?php
/**
 * 博翔零售快速报销售系统
 * 文件：platform_auth.php
 * 博翔软件 · 2026
 *
 * 平台运营端（总后台）鉴权：platform 角色登录 + 会话 + CSRF。
 */
require_once __DIR__ . '/db.php';

function platform_user_login(string $username, string $password): ?array {
    $st = db()->prepare("SELECT id, username, password_hash, failed_attempts, locked_until FROM user WHERE username = ? AND role = 'platform' AND status = 1 LIMIT 1");
    $st->execute([$username]);
    $row = $st->fetch();
    if (!$row || !password_verify($password, $row['password_hash'])) {
        return null;
    }
    return $row;
}

function platform_start(): void {
    if (session_status() === PHP_SESSION_NONE) {
        session_start();
    }
}

function platform_require_login(): void {
    platform_start();
    if (empty($_SESSION['platform_user'])) {
        header('Location: /platform/login.php');
        exit;
    }
}

function platform_csrf_token(): string {
    platform_start();
    if (empty($_SESSION['platform_csrf'])) {
        $_SESSION['platform_csrf'] = bin2hex(random_bytes(16));
    }
    return $_SESSION['platform_csrf'];
}

function platform_csrf_field(): string {
    return '<input type="hidden" name="csrf" value="' . htmlspecialchars(platform_csrf_token(), ENT_QUOTES) . '">';
}

function platform_csrf_check(): void {
    platform_start();
    $sent = (string)($_POST['csrf'] ?? '');
    if (!hash_equals((string)($_SESSION['platform_csrf'] ?? ''), $sent)) {
        http_response_code(403);
        exit('CSRF 校验失败，请返回重试');
    }
}
