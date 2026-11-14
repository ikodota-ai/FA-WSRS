<?php
/**
 * 博翔零售快速报销售系统
 * 文件：guard.php
 * 博翔软件 · 2026
 */
require_once __DIR__ . '/../../lib/db.php';
require_once __DIR__ . '/../../lib/admin_auth.php';
admin_require_login();
$tenantId = admin_tenant_id();


