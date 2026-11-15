-- V24 存量企业补建开户默认角色：运营管理(ops)/财务管理(finance)/代管账号(agent)
-- 新开户由 TenantDefaultRoleService.seedDefaults 自动创建，本迁移仅覆盖存量企业（幂等）
-- 菜单与代码一致：ops=工作台/商家/门店/商品/销售/退货/大屏/报表/通知/活码；finance=计费充值；agent=工作台/销售查询/报表（数据范围子账号页勾）

SET @rid := (SELECT COALESCE(MAX(role_id), 924000000) FROM sys_role WHERE role_id BETWEEN 924000000 AND 924999999);
INSERT INTO sys_role (role_id, tenant_id, role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time, remark)
SELECT (@rid := @rid + 1), t.tenant_id, v.role_name, v.role_key, v.role_sort, v.data_scope, 1, 1, '0', '0', 1, NOW(), '开户默认角色（V24）'
FROM sys_tenant t
JOIN (
    SELECT '运营管理' AS role_name, 'ops' AS role_key, 2 AS role_sort, '1' AS data_scope
    UNION ALL SELECT '财务管理', 'finance', 3, '1'
    UNION ALL SELECT '代管账号', 'agent', 4, '2'
) v
WHERE t.tenant_id <> '000000' AND t.del_flag = '0'
  AND NOT EXISTS (SELECT 1 FROM sys_role r WHERE r.tenant_id = t.tenant_id AND r.role_key = v.role_key AND r.del_flag = '0');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.mid FROM sys_role r
JOIN (
    SELECT 'ops' AS rk, 9000 AS mid UNION ALL SELECT 'ops',9001 UNION ALL SELECT 'ops',9002
    UNION ALL SELECT 'ops',9003 UNION ALL SELECT 'ops',9004 UNION ALL SELECT 'ops',9005
    UNION ALL SELECT 'ops',9006 UNION ALL SELECT 'ops',9007 UNION ALL SELECT 'ops',9008
    UNION ALL SELECT 'ops',9011 UNION ALL SELECT 'ops',9013
    UNION ALL SELECT 'finance',9000 UNION ALL SELECT 'finance',9009
    UNION ALL SELECT 'agent',9000 UNION ALL SELECT 'agent',9001 UNION ALL SELECT 'agent',9005 UNION ALL SELECT 'agent',9008
) m ON r.role_key = m.rk
WHERE r.del_flag = '0' AND r.tenant_id <> '000000'
  AND NOT EXISTS (SELECT 1 FROM (SELECT * FROM sys_role_menu) x WHERE x.role_id = r.role_id AND x.menu_id = m.mid);
