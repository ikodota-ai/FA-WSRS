<?php
require_once __DIR__ . '/../lib/factory_auth.php';
factory_start();
$_SESSION = [];
session_destroy();
header('Location: /factory/login.php');
exit;
