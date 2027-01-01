-- V47 收费项目统一入口：只读后检

SELECT menu_id, menu_name, parent_id, path, component, perms, visible, status
FROM sys_menu
WHERE menu_id IN (9102, 9113, 9115)
ORDER BY menu_id;

SELECT COUNT(*) AS missing_role_grant_count
FROM (
    SELECT DISTINCT rm.role_id
    FROM sys_role_menu rm
    WHERE rm.menu_id IN (9102, 9113)
) expected
WHERE NOT EXISTS (
    SELECT 1 FROM sys_role_menu x
    WHERE x.role_id = expected.role_id AND x.menu_id = 9115
);

SELECT role_id,
       MAX(CASE WHEN menu_id = 9102 THEN 1 ELSE 0 END) AS has_item_permission,
       MAX(CASE WHEN menu_id = 9113 THEN 1 ELSE 0 END) AS has_period_permission,
       MAX(CASE WHEN menu_id = 9115 THEN 1 ELSE 0 END) AS has_pricing_entry
FROM sys_role_menu
WHERE menu_id IN (9102, 9113, 9115)
GROUP BY role_id
ORDER BY role_id;
