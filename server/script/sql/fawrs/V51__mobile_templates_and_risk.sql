-- V51 移动端视觉模板与企业移动外观权限。
-- 可重复执行；901103 若被其他权限占用，只跳过授权并给出警告，不覆盖原菜单。

SET @v51_column_exists := (
  SELECT COUNT(1) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'tenant_brand'
    AND COLUMN_NAME = 'mobile_template'
);

SET @v51_ddl := IF(@v51_column_exists = 0,
  'ALTER TABLE tenant_brand ADD COLUMN mobile_template varchar(32) NOT NULL DEFAULT ''TAG_WORKSHOP'' COMMENT ''移动端风格模板'' AFTER theme_color',
  'SELECT 1');

PREPARE v51_stmt FROM @v51_ddl;
EXECUTE v51_stmt;
DEALLOCATE PREPARE v51_stmt;

UPDATE tenant_brand
SET mobile_template = 'TAG_WORKSHOP'
WHERE mobile_template IS NULL OR mobile_template = '';

INSERT INTO sys_menu (
  menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
  menu_type, visible, status, perms, icon, create_by, create_time, remark
)
SELECT 901103, '移动外观', 9011, 3, '', NULL, 1, 0, 'F', '0', '0',
       'fawrs:appearance:edit', '#', 1, NOW(), '企业员工选择移动端视觉模板'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id = 901103);

SET @v51_menu_ready := (
  SELECT COUNT(1) FROM sys_menu
  WHERE menu_id = 901103 AND perms = 'fawrs:appearance:edit'
);

UPDATE sys_tenant_package
SET menu_ids = CONCAT(menu_ids, ',901103')
WHERE @v51_menu_ready = 1
  AND FIND_IN_SET('9011', menu_ids) > 0
  AND FIND_IN_SET('901103', menu_ids) = 0;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, 901103
FROM sys_role r
WHERE @v51_menu_ready = 1
  AND r.del_flag = '0'
  AND r.tenant_id <> '000000'
  AND r.role_key IN ('admin', 'ops')
  AND NOT EXISTS (
    SELECT 1 FROM (SELECT role_id, menu_id FROM sys_role_menu) x
    WHERE x.role_id = r.role_id AND x.menu_id = 901103
  );

SELECT CASE
  WHEN @v51_menu_ready = 1 THEN 'V51 OK: mobile_template and fawrs:appearance:edit ready'
  ELSE 'V51 WARNING: menu_id 901103 belongs to another permission; grant was skipped'
END AS v51_result;
