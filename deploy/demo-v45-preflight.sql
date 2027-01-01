-- V45 / 990424 演示重建前只读检查（不会修改数据）

SELECT tenant_id, company_name, status, del_flag, package_id, expire_time
FROM sys_tenant
WHERE tenant_id IN ('000000', '990424');

SELECT u.user_id, u.user_name, u.status, r.role_key
FROM sys_user u
JOIN sys_user_role ur ON ur.user_id = u.user_id
JOIN sys_role r ON r.role_id = ur.role_id
WHERE u.tenant_id = '990424' AND r.role_key = 'admin';

SELECT 'qrcode_payment_order' AS table_name, COUNT(*) AS protected_count
FROM qrcode_payment_order
WHERE tenant_id = '990424'
  AND COALESCE(channel, '') <> 'mock'
  AND status IN ('SUCCESS', 'PROCESSING', 'UNKNOWN')
UNION ALL
SELECT 'staff_payout_order', COUNT(*)
FROM staff_payout_order
WHERE tenant_id = '990424'
  AND COALESCE(channel, '') <> 'mock'
  AND status IN ('SUCCESS', 'PROCESSING', 'UNKNOWN')
UNION ALL
SELECT 'qrcode_claim_log', COUNT(*)
FROM qrcode_claim_log
WHERE tenant_id = '990424'
  AND COALESCE(channel, '') <> 'mock'
  AND status = '0'
  AND channel_order_no IS NOT NULL;

SELECT tenant_id, config_key, config_value
FROM sys_config
WHERE tenant_id = '000000'
  AND config_key IN ('fawrs.demo.mode', 'fawrs.demo.tenants', 'fawrs.demo.reset-time',
                     'fawrs.demo.readonly-users');

SELECT user_id, user_name, status
FROM sys_user
WHERE tenant_id = '000000' AND user_name = 'demo';
