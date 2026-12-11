-- V28 溯源运营记录查询索引与导出权限。

alter table qrcode_unique_code
    add key idx_quc_report_order (report_order_no),
    add key idx_quc_create_time (tenant_id, create_time);

alter table qrcode_scan_log
    add key idx_qsl_scene_time (tenant_id, scene, create_time),
    add key idx_qsl_result_time (tenant_id, result, create_time);

alter table qrcode_claim_log
    add key idx_qcl_create_time (tenant_id, create_time),
    add key idx_qcl_status (tenant_id, status);

insert into sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time, remark)
values (901302, '活码记录导出', 9013, 2, '', null, 1, 0, 'F', '0', '0',
        'fawrs:qrcode:export', '#', 1, now(), '溯源码、扫码和领取发放记录导出');

update sys_tenant_package
set menu_ids = concat(menu_ids, ',901302')
where package_id = 900001
  and find_in_set('9013', menu_ids)
  and not find_in_set('901302', menu_ids);

insert into sys_role_menu (role_id, menu_id)
select r.role_id, 901302
from sys_role r
where r.del_flag = '0'
  and r.tenant_id <> '000000'
  and r.role_key in ('admin', 'ops')
  and not exists (select 1 from sys_role_menu rm where rm.role_id = r.role_id and rm.menu_id = 901302);
