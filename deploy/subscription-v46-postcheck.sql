-- V46 部署后核验（只读）。如结果与说明不一致，先暂停新增企业和续费操作。

SELECT billing_mode, COUNT(*) AS config_count
FROM tenant_billing_config
GROUP BY billing_mode
ORDER BY billing_mode;

SELECT t.tenant_id, t.company_name, t.status, t.expire_time,
       c.billing_mode, c.trial_used, c.disabled_reason
FROM sys_tenant t
LEFT JOIN tenant_billing_config c ON c.tenant_id = t.tenant_id
WHERE t.del_flag = '0'
ORDER BY t.tenant_id;

SELECT COUNT(*) AS missing_config_count
FROM sys_tenant t
LEFT JOIN tenant_billing_config c ON c.tenant_id = t.tenant_id
WHERE t.del_flag = '0'
  AND c.tenant_id IS NULL;

SELECT order_type, status, COUNT(*) AS order_count,
       SUM(CASE WHEN package_id IS NULL THEN 1 ELSE 0 END) AS null_package_count,
       SUM(CASE WHEN service_plan_id IS NULL THEN 1 ELSE 0 END) AS null_service_plan_count
FROM pay_order
GROUP BY order_type, status
ORDER BY order_type, status;

SELECT id, name, months, price, sort, status
FROM tenant_service_plan
ORDER BY sort, id;

SELECT change_type, COUNT(*) AS record_count, MIN(create_time) AS first_time,
       MAX(create_time) AS last_time
FROM tenant_renewal_record
GROUP BY change_type;

SELECT menu_id, menu_name, parent_id, path, component, perms, status
FROM sys_menu
WHERE menu_id IN (9113, 9114)
   OR perms IN ('fawrs:platform:servicePlan', 'fawrs:platform:tenantRenew')
ORDER BY menu_id;

SELECT config_key, config_value
FROM sys_config
WHERE tenant_id = '000000'
  AND config_key IN ('fawrs.subscription.default-trial-days',
                     'fawrs.subscription.renew-grace-days')
ORDER BY config_key;
