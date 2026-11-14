-- V15 活码营销菜单（M11-11.3）
-- ① 菜单 9013 活码营销（企业业务目录，perms fawrs:qrcode:list）
-- ② 套餐 900001 加 9013（新开户企业自动获得）
-- ③ 存量企业管理员角色 900001/900002 role_menu 同步。新装按 V1→V15 顺序执行即可，存量库执行本文件完成迁移。

-- 1) 菜单
insert into sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
values (9013, '活码营销', 9000, 13, 'qrcode', 'fawrs/qrcode/index', 1, 0, 'C', '0', '0', 'fawrs:qrcode:list', 'code', 1, now(), '一物一码活码：活动/批次/导入生成/QR下载/码值导出');

-- 2) 套餐 900001 加 9013
update sys_tenant_package
set menu_ids = '1,101,1008,1009,1010,1011,1012,9000,9001,9002,9003,9004,9005,9006,9007,9008,9009,9010,9011,9012,9013'
where package_id = 900001;

-- 3) 存量企业管理员角色同步加 9013
insert into sys_role_menu (role_id, menu_id)
select rr.role_id, 9013
from (select 900001 as role_id union all select 900002) rr
where not exists (select 1 from sys_role_menu rm
                  where rm.role_id = rr.role_id and rm.menu_id = 9013);
