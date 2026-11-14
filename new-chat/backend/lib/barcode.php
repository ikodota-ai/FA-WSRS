<?php
/**
 * 博翔零售快速报销售系统
 * 文件：barcode.php
 * 博翔软件 · 2026
 */
// 按条码查询 SKU（支持 barcode / barcode2 / barcode3 任一匹配）
require_once __DIR__ . '/db.php';

function find_sku_by_barcode(int $tenantId, string $barcode): ?array {
    $st = db()->prepare(
        'SELECT ps.id, ps.product_id, ps.barcode, ps.color_code, ps.color_name, ps.size_code, ps.size_name,
                p.code, p.name AS product_name, p.retail_price
         FROM product_sku ps
         JOIN product p ON p.id = ps.product_id
         WHERE ps.tenant_id = ? AND (ps.barcode = ? OR ps.barcode2 = ? OR ps.barcode3 = ?) AND ps.status = 1
         LIMIT 1'
    );
    $st->execute([$tenantId, $barcode, $barcode, $barcode]);
    $row = $st->fetch();
    return $row ?: null;
}


