<?php
/**
 * 博翔零售快速报销售系统
 * 文件：product_list.php
 * 博翔软件 · 2026
 *
 * 已废弃：商品建档/列表已迁移至批发商后台页面（backend/admin/products.php）。
 * 本接口保留仅为占位，不再提供功能。
 */
header('Content-Type: application/json; charset=utf-8');
http_response_code(410);
echo json_encode(['code' => 410, 'msg' => '此接口已迁移至批发商后台页面'], JSON_UNESCAPED_UNICODE);
exit;
