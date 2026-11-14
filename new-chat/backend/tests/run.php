<?php
/**
 * 博翔零售快速报销售系统
 * 文件：run.php
 * 博翔软件 · 2026
 */
// 条码查询 SKU 的冒烟测试（需先导入 sql/schema.sql 与 sql/seed.sql）
require __DIR__ . '/TestCase.php';
require __DIR__ . '/../lib/db.php';
require __DIR__ . '/../lib/barcode.php';

$sku = find_sku_by_barcode(1, '10010101');
assert_eq('T1001', $sku['code'] ?? null, 'barcode 10010101 should hit T1001');
assert_eq('红色', $sku['color_name'] ?? null, 'barcode 10010101 color should be 红色');
assert_eq('S', $sku['size_name'] ?? null, 'barcode 10010101 size should be S');

$none = find_sku_by_barcode(1, '99999999');
assert_eq(null, $none, 'unknown barcode should return null');

echo "pass={$GLOBALS['__pass']} fail={$GLOBALS['__fail']}\n";
exit($GLOBALS['__fail'] > 0 ? 1 : 0);


