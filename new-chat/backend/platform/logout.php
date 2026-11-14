<?php
require_once __DIR__ . '/../lib/platform_auth.php';
platform_start();
$_SESSION = [];
session_destroy();
header('Location: /platform/login.php');
exit;
