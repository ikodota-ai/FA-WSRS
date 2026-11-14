<?php
/**
 * 博翔零售快速报销售系统
 * 文件：logout.php
 * 博翔软件 · 2026
 */
require_once __DIR__ . '/../lib/admin_auth.php';
admin_start();
$_SESSION = [];
session_destroy();
header('Location: /admin/login.php');
exit;


