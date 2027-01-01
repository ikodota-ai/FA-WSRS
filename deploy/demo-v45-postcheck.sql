-- V45 / 990424 演示重建后检查

SELECT COUNT(*) AS impersonation_table_exists
FROM information_schema.tables
WHERE table_schema = DATABASE() AND table_name = 'platform_impersonation_log';

SELECT menu_id, perms, status
FROM sys_menu
WHERE menu_id IN (9111, 9112)
ORDER BY menu_id;

SELECT tenant_id, config_key, config_value
FROM sys_config
WHERE tenant_id = '000000'
  AND config_key IN ('fawrs.demo.mode', 'fawrs.demo.tenants', 'fawrs.demo.reset-time');

SELECT u.user_id, u.user_name, r.role_key, s.scoped_tenant_id
FROM sys_user u
JOIN sys_user_role ur ON ur.user_id = u.user_id
JOIN sys_role r ON r.role_id = ur.role_id
LEFT JOIN user_tenant_scope s ON s.user_id = u.user_id
WHERE u.tenant_id = '000000' AND u.user_name = 'demo';

SELECT 'product' AS item, COUNT(*) AS row_count FROM product WHERE tenant_id = '990424'
UNION ALL SELECT 'product_sku', COUNT(*) FROM product_sku WHERE tenant_id = '990424'
UNION ALL SELECT 'qrcode_unique_code', COUNT(*) FROM qrcode_unique_code WHERE tenant_id = '990424'
UNION ALL SELECT 'sale_order', COUNT(*) FROM sale_order WHERE tenant_id = '990424'
UNION ALL SELECT 'qrcode_claim_log', COUNT(*) FROM qrcode_claim_log WHERE tenant_id = '990424'
UNION ALL SELECT 'sale_return_order', COUNT(*) FROM sale_return_order WHERE tenant_id = '990424'
UNION ALL SELECT 'staff_commission_record', COUNT(*) FROM staff_commission_record WHERE tenant_id = '990424'
UNION ALL SELECT 'mall_order', COUNT(*) FROM mall_order WHERE tenant_id = '990424'
UNION ALL SELECT 'warehouse_shipment', COUNT(*) FROM warehouse_shipment WHERE tenant_id = '990424';

SELECT status, COUNT(*) AS count
FROM platform_impersonation_log
WHERE target_tenant_id = '990424'
GROUP BY status;
