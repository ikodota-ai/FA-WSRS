<?php
require_once __DIR__ . '/../../lib/db.php';
require_once __DIR__ . '/../../lib/factory_auth.php';
factory_require_login();
$factoryId = factory_id();
