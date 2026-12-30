-- V41 企业仓库发货扫码与退货收货（MySQL 5.7）

alter table store
    add column org_type varchar(16) not null default 'STORE'
        comment '组织类型(STORE门店/WAREHOUSE企业仓库)' after merchant_id,
    add column contact_name varchar(64) null comment '仓库联系人' after name,
    add column contact_phone varchar(32) null comment '仓库联系电话' after contact_name,
    modify column merchant_id bigint null comment '所属商家id；仓库为空',
    modify column password varchar(100) null comment '门店登录密码；仓库为空',
    add key idx_store_org_type (tenant_id, org_type, status);

alter table sale_order
    add column business_channel varchar(16) not null default 'STORE'
        comment '业务渠道(STORE门店/WAREHOUSE仓库/MALL商城补报)' after source,
    add column report_operator_type varchar(20) null comment '上报操作人身份' after report_channel,
    add column report_operator_id bigint null comment '上报操作人ID' after report_operator_type,
    add column report_operator_name varchar(64) null comment '上报操作人姓名快照' after report_operator_id,
    modify column merchant_id bigint null comment '商家id；企业仓库单为空',
    add key idx_order_channel_date (tenant_id, business_channel, biz_date);

update sale_order
set business_channel = 'MALL'
where external_order_no is not null and external_order_no <> '';

alter table sale_return_order
    add column operator_type varchar(20) null comment '退货操作人身份' after reason,
    add column operator_id bigint null comment '退货操作人ID' after operator_type,
    add column operator_name varchar(64) null comment '退货操作人姓名快照' after operator_id;

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 9017, '仓储管理', 9000, 17, 'warehouse', 'fawrs/warehouse/index', 1, 0,
       'C', '0', '0', 'fawrs:warehouse:list', 'house', 1, now(), '企业仓库与扫码作业权限'
from dual where not exists (select 1 from sys_menu where menu_id = 9017);

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 901701, '新建仓库', 9017, 1, '', null, 1, 0,
       'F', '0', '0', 'fawrs:warehouse:add', '#', 1, now(), '新建企业仓库'
from dual where not exists (select 1 from sys_menu where menu_id = 901701);

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 901702, '编辑仓库', 9017, 2, '', null, 1, 0,
       'F', '0', '0', 'fawrs:warehouse:edit', '#', 1, now(), '编辑、启停企业仓库'
from dual where not exists (select 1 from sys_menu where menu_id = 901702);

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 901703, '手机发货扫码', 9017, 3, '', null, 1, 0,
       'F', '0', '0', 'fawrs:warehouse:ship', '#', 1, now(), '仓库小程序/H5扫码发货'
from dual where not exists (select 1 from sys_menu where menu_id = 901703);

insert into sys_menu (
    menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
    menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 901704, '手机退货收货', 9017, 4, '', null, 1, 0,
       'F', '0', '0', 'fawrs:warehouse:return', '#', 1, now(), '仓库小程序/H5扫码退货'
from dual where not exists (select 1 from sys_menu where menu_id = 901704);

update sys_tenant_package
set menu_ids = concat(menu_ids, ',9017')
where package_id = 900001 and find_in_set('9017', menu_ids) = 0;
update sys_tenant_package
set menu_ids = concat(menu_ids, ',901701,901702,901703,901704')
where package_id = 900001 and find_in_set('901701', menu_ids) = 0;

insert into sys_role_menu (role_id, menu_id)
select r.role_id, m.menu_id
from sys_role r
join (
    select 9017 as menu_id union all select 901701 union all select 901702
    union all select 901703 union all select 901704
) m
where r.del_flag = '0'
  and r.tenant_id <> '000000'
  and r.role_key in ('admin', 'ops')
  and not exists (
      select 1 from (select role_id, menu_id from sys_role_menu) x
      where x.role_id = r.role_id and x.menu_id = m.menu_id
  );

set @rid := (select coalesce(max(role_id), 924000000) from sys_role where role_id between 924000000 and 924999999);
insert into sys_role (
    role_id, tenant_id, role_name, role_key, role_sort, data_scope,
    menu_check_strictly, dept_check_strictly, status, del_flag,
    create_by, create_time, remark
)
select (@rid := @rid + 1), t.tenant_id, '仓管', 'warehouse', 5, '5',
       1, 1, '0', '0', 1, now(), '开户默认角色（V41）'
from sys_tenant t
where t.tenant_id <> '000000' and t.del_flag = '0'
  and not exists (
      select 1 from sys_role r
      where r.tenant_id = t.tenant_id and r.role_key = 'warehouse' and r.del_flag = '0'
  );

insert into sys_role_menu (role_id, menu_id)
select r.role_id, m.menu_id
from sys_role r
join (
    select 9000 as menu_id union all select 9017
    union all select 901703 union all select 901704
) m
where r.del_flag = '0'
  and r.tenant_id <> '000000'
  and r.role_key = 'warehouse'
  and not exists (
      select 1 from (select role_id, menu_id from sys_role_menu) x
      where x.role_id = r.role_id and x.menu_id = m.menu_id
  );
