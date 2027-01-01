-- V47 收费项目统一入口：只读预检（MySQL 5.7）

SELECT DATABASE() AS current_database, VERSION() AS mysql_version, NOW() AS checked_at;

SELECT menu_id, menu_name, parent_id, path, component, perms, visible, status, remark
FROM sys_menu
WHERE menu_id IN (9102, 9113, 9115)
ORDER BY menu_id;

SELECT COUNT(*) AS menu_9115_conflict_count
FROM sys_menu
WHERE menu_id = 9115
  AND NOT (
      component = 'fawrs/platform/pricing/index'
      AND perms = 'fawrs:platform:pricing'
      AND remark = 'FA-WSRS unified billing pricing entry'
  );

SELECT rm.menu_id, COUNT(DISTINCT rm.role_id) AS role_count
FROM sys_role_menu rm
WHERE rm.menu_id IN (9102, 9113)
GROUP BY rm.menu_id
ORDER BY rm.menu_id;

SELECT role_id, COUNT(*) AS pricing_grant_count
FROM sys_role_menu
WHERE menu_id = 9115
GROUP BY role_id;
