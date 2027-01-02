SELECT mobile_template, COUNT(1) AS brand_count
FROM tenant_brand
GROUP BY mobile_template;

SELECT menu_id, menu_name, parent_id, perms, status
FROM sys_menu
WHERE menu_id = 901103;

SELECT r.tenant_id, r.role_key, COUNT(rm.menu_id) AS appearance_granted
FROM sys_role r
LEFT JOIN sys_role_menu rm
  ON rm.role_id = r.role_id AND rm.menu_id = 901103
WHERE r.del_flag = '0'
  AND r.tenant_id <> '000000'
  AND r.role_key IN ('admin', 'ops')
GROUP BY r.tenant_id, r.role_key
ORDER BY r.tenant_id, r.role_key;
