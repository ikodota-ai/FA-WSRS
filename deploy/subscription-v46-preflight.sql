-- V46 企业统一开户与服务续费：部署前只读检查（MySQL 5.7，不修改数据）
-- 前提：目标库已升级到 V45，且当前连接使用 RDS 中的 fawrs 库。

SELECT DATABASE() AS current_database, VERSION() AS mysql_version, NOW() AS checked_at;

SELECT table_name
FROM information_schema.tables
WHERE table_schema = DATABASE()
  AND table_name IN ('sys_tenant', 'tenant_billing_config', 'pay_order',
                     'tenant_service_plan', 'tenant_renewal_record')
ORDER BY table_name;

SELECT table_name, column_name, column_type, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND (
      (table_name = 'tenant_billing_config'
          AND column_name IN ('billing_mode', 'trial_used', 'trial_start_time',
                              'trial_end_time', 'disabled_reason'))
      OR (table_name = 'pay_order'
          AND column_name IN ('order_type', 'service_plan_id', 'service_months', 'package_id'))
  )
ORDER BY table_name, ordinal_position;

SELECT status, COUNT(*) AS tenant_count
FROM sys_tenant
WHERE del_flag = '0'
GROUP BY status;

SELECT t.tenant_id, t.company_name, t.status, t.expire_time,
       c.tenant_id AS config_exists
FROM sys_tenant t
LEFT JOIN tenant_billing_config c ON c.tenant_id = t.tenant_id
WHERE t.del_flag = '0'
  AND c.tenant_id IS NULL
ORDER BY t.tenant_id;

SELECT tenant_id, COUNT(*) AS config_rows
FROM tenant_billing_config
GROUP BY tenant_id
HAVING COUNT(*) > 1;

SELECT tenant_id, company_name, status, expire_time
FROM sys_tenant
WHERE del_flag = '0'
  AND status = '1'
ORDER BY expire_time, tenant_id;

SELECT COUNT(*) AS pay_order_count,
       SUM(CASE WHEN package_id IS NULL THEN 1 ELSE 0 END) AS null_package_count,
       SUM(CASE WHEN status = 'SUCCESS' THEN 1 ELSE 0 END) AS success_order_count
FROM pay_order;

SELECT menu_id, menu_name, parent_id, path, component, perms, status
FROM sys_menu
WHERE menu_id IN (122, 9101, 9102, 9113, 9114)
   OR perms IN ('fawrs:platform:servicePlan', 'fawrs:platform:tenantRenew')
ORDER BY menu_id;

SELECT config_id, tenant_id, config_key, config_value
FROM sys_config
WHERE config_id IN (900007, 900008)
   OR (tenant_id = '000000'
       AND config_key IN ('fawrs.subscription.default-trial-days',
                          'fawrs.subscription.renew-grace-days'))
ORDER BY config_id;

SELECT role_id, role_name, role_key, tenant_id
FROM sys_role
WHERE role_key = 'admin'
ORDER BY tenant_id, role_id;
