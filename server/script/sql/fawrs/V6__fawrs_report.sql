-- ----------------------------
-- FA-WSRS V6：销售报表菜单（M2 后台报表）
-- ----------------------------

-- 菜单：销售报表（挂批发业务目录）
insert into sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
values (9008, '销售报表', 9000, 8, 'report', 'fawrs/report/index', 1, 0, 'C', '0', '0', 'fawrs:report:list', 'chart', 1, now(), '');

-- 套餐与租户管理员角色补授权
update sys_tenant_package set menu_ids = concat(menu_ids, ',9008') where package_id = 900001 and menu_ids not like '%9008%';
insert into sys_role_menu (role_id, menu_id) values (900001, 9008), (900002, 9008);
