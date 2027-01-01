-- V47 收费项目统一入口。MySQL 5.7；可重复执行，不修改价格、订单或支付数据。

insert into sys_menu
    (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
select 9115, '收费项目', 9100, 2, 'pricing', 'fawrs/platform/pricing/index', 1, 0, 'C', '0', '0',
       'fawrs:platform:pricing', 'money', 1, now(), 'FA-WSRS unified billing pricing entry'
from dual
where not exists (select 1 from sys_menu where menu_id = 9115);

set @v47_pricing_ready = (
    select count(*) from sys_menu
    where menu_id = 9115
      and component = 'fawrs/platform/pricing/index'
      and perms = 'fawrs:platform:pricing'
      and remark = 'FA-WSRS unified billing pricing entry'
);

update sys_menu
set menu_name = '收费项目', parent_id = 9100, order_num = 2, path = 'pricing',
    component = 'fawrs/platform/pricing/index', is_frame = 1, is_cache = 0,
    menu_type = 'C', visible = '0', status = '0', perms = 'fawrs:platform:pricing',
    icon = 'money', remark = 'FA-WSRS unified billing pricing entry'
where menu_id = 9115 and @v47_pricing_ready = 1;

update sys_menu
set visible = '1', component = 'fawrs/platform/pricing/index'
where menu_id in (9102, 9113) and @v47_pricing_ready = 1;

insert ignore into sys_role_menu (role_id, menu_id)
select distinct rm.role_id, 9115
from sys_role_menu rm
where rm.menu_id in (9102, 9113)
  and @v47_pricing_ready = 1;
