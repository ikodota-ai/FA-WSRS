SELECT TABLE_SCHEMA, TABLE_NAME, COLUMN_NAME, COLUMN_TYPE, COLUMN_DEFAULT
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'tenant_brand'
  AND COLUMN_NAME = 'mobile_template';

SELECT menu_id, menu_name, parent_id, perms, status
FROM sys_menu
WHERE menu_id = 901103 OR perms = 'fawrs:appearance:edit';

SELECT package_id, package_name,
       FIND_IN_SET('9011', menu_ids) AS has_notice_menu,
       FIND_IN_SET('901103', menu_ids) AS has_appearance_menu
FROM sys_tenant_package
WHERE FIND_IN_SET('9011', menu_ids) > 0;

SELECT tenant_id, role_id, role_key, role_name
FROM sys_role
WHERE del_flag = '0'
  AND tenant_id <> '000000'
  AND role_key IN ('admin', 'ops')
ORDER BY tenant_id, role_key;
