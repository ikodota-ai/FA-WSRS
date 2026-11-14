<?php
/**
 * 博翔零售快速报销售系统
 * 文件：cors.php
 * 博翔软件 · 2026
 */
// CORS（供 H5 网页端跨域调用）
function apply_cors(): void {
    header('Access-Control-Allow-Origin: *');
    header('Access-Control-Allow-Methods: GET, POST, OPTIONS');
    header('Access-Control-Allow-Headers: Content-Type, Authorization, X-Tenant-Id');
    if (($_SERVER['REQUEST_METHOD'] ?? 'GET') === 'OPTIONS') {
        http_response_code(204);
        exit;
    }
}


