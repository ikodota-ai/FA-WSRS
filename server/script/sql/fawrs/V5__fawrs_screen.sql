-- ----------------------------
-- FA-WSRS V5：销售大屏菜单（M2 批发商大屏）
-- ----------------------------

-- 菜单：销售大屏（挂批发业务目录；全屏静态路由 /fawrs/screen 优先匹配）
insert into sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
values (9007, '销售大屏', 9000, 7, 'screen', 'fawrs/screen/index', 1, 0, 'C', '0', '0', 'fawrs:screen:stats', 'monitor', 1, now(), '');

-- 套餐与租户管理员角色补授权
update sys_tenant_package set menu_ids = concat(menu_ids, ',9007') where package_id = 900001 and menu_ids not like '%9007%';
insert into sys_role_menu (role_id, menu_id) values (900001, 9007), (900002, 9007);
