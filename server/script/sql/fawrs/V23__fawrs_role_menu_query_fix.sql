-- V23 修复：企业管理员「角色管理→新增角色」报「当前操作没有权限」
-- 原因：新增弹窗加载菜单树 /system/menu/treeselect 要求 system:menu:query（按钮 1013），套餐未包含
-- 方案：只授「菜单查询」按钮（1013），不放「菜单管理」页面（102）
--   安全性：treeselect 按用户角色过滤菜单（selectMenuList 非超管走 buildMenuByUserSql），企业只能看到并分配自己套餐内的菜单，不会越权
UPDATE sys_tenant_package SET menu_ids = CONCAT(menu_ids, ',1013') WHERE package_id=900001 AND NOT FIND_IN_SET('1013', menu_ids);

-- 存量企业管理员角色（各租户 role_key='admin'）补授权（幂等）
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, 1013 FROM sys_role r
WHERE r.role_key='admin' AND r.del_flag='0'
  AND NOT EXISTS (SELECT 1 FROM (SELECT * FROM sys_role_menu) rm WHERE rm.role_id=r.role_id AND rm.menu_id=1013);
