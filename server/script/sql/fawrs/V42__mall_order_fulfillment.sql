-- V42 商城订单履约、仓库出库与 SKU 净销量（MySQL 5.7）
-- 执行前先运行 deploy/mall-v42-preflight.sql。

create table mall_order (
  id bigint auto_increment primary key,
  tenant_id varchar(20) not null,
  external_mch_id varchar(32) not null,
  external_order_no varchar(80) not null,
  external_sale_time datetime null,
  merchant_id bigint null,
  store_id bigint null,
  salesperson_id bigint null,
  salesperson_name varchar(64) null,
  status varchar(20) not null default 'PENDING',
  source_batch_id bigint null,
  content_hash char(64) not null,
  version int not null default 0,
  close_reason varchar(500) null,
  cancel_reason varchar(500) null,
  create_by bigint null,
  create_time datetime null,
  update_by bigint null,
  update_time datetime null,
  closed_time datetime null,
  unique key uk_mall_order_external (tenant_id, external_mch_id, external_order_no),
  key idx_mall_order_status (tenant_id, status, update_time),
  key idx_mall_order_store (tenant_id, store_id)
) engine=innodb default charset=utf8mb4 comment='商城溯源商品履约单';

create table mall_order_item (
  id bigint auto_increment primary key,
  tenant_id varchar(20) not null,
  order_id bigint not null,
  source_row_no int null,
  sku_id bigint not null,
  barcode varchar(64) not null,
  product_code varchar(64) not null,
  product_name varchar(128) not null,
  color_name varchar(64) not null,
  size_name varchar(64) not null,
  unit_price decimal(12,2) not null default 0,
  ordered_qty int not null,
  shipped_qty int not null default 0,
  create_time datetime null,
  update_time datetime null,
  key idx_mall_item_order (order_id),
  key idx_mall_item_sku (tenant_id, sku_id)
) engine=innodb default charset=utf8mb4 comment='商城履约单SKU明细';

create table mall_import_row (
  id bigint auto_increment primary key,
  tenant_id varchar(20) not null,
  batch_id bigint not null,
  row_no int not null,
  external_order_no varchar(80) null,
  raw_product_code varchar(64) null,
  raw_color_name varchar(64) null,
  raw_size_name varchar(64) null,
  raw_barcode varchar(64) null,
  raw_qty int null,
  raw_content text null,
  result_status varchar(24) not null,
  sku_id bigint null,
  message varchar(1000) null,
  reprocessed_time datetime null,
  reprocessed_by bigint null,
  create_time datetime null,
  key idx_mall_import_batch (batch_id),
  key idx_mall_import_order (tenant_id, external_order_no),
  key idx_mall_import_status (batch_id, result_status)
) engine=innodb default charset=utf8mb4 comment='商城导入原始行与跳过记录';

create table warehouse_shipment (
  id bigint auto_increment primary key,
  tenant_id varchar(20) not null,
  shipment_no varchar(64) not null,
  warehouse_id bigint not null,
  mall_order_id bigint null,
  sale_order_id bigint null,
  ship_type varchar(20) not null,
  request_id varchar(64) not null,
  operator_type varchar(20) null,
  operator_id bigint null,
  operator_name varchar(64) null,
  status varchar(20) not null default 'CONFIRMED',
  remark varchar(500) null,
  create_time datetime null,
  confirm_time datetime null,
  unique key uk_shipment_request (tenant_id, request_id),
  key idx_shipment_order (mall_order_id),
  key idx_shipment_warehouse (tenant_id, warehouse_id, create_time)
) engine=innodb default charset=utf8mb4 comment='仓库出库单';

create table warehouse_shipment_item (
  id bigint auto_increment primary key,
  tenant_id varchar(20) not null,
  shipment_id bigint not null,
  mall_order_item_id bigint null,
  sku_id bigint not null,
  barcode varchar(64) not null,
  product_code varchar(64) not null,
  product_name varchar(128) not null,
  color_name varchar(64) not null,
  size_name varchar(64) not null,
  qty int not null,
  exception_qty int not null default 0,
  key idx_shipment_item (shipment_id)
) engine=innodb default charset=utf8mb4 comment='仓库出库SKU明细';

create table warehouse_shipment_code (
  id bigint auto_increment primary key,
  tenant_id varchar(20) not null,
  shipment_id bigint not null,
  shipment_item_id bigint not null,
  order_id bigint not null,
  order_item_id bigint not null,
  code_id bigint not null,
  cycle_id bigint not null,
  unique_value varchar(64) not null,
  exception_flag char(1) not null default '0',
  create_time datetime null,
  unique key uk_shipment_code_cycle (cycle_id),
  key idx_shipment_code_shipment (shipment_id),
  key idx_shipment_code_value (unique_value)
) engine=innodb default charset=utf8mb4 comment='出库单与溯源码关系';

create table warehouse_order_exception (
  id bigint auto_increment primary key,
  tenant_id varchar(20) not null,
  order_id bigint not null,
  shipment_id bigint not null,
  code_id bigint null,
  exception_type varchar(32) not null,
  expected_sku_id bigint null,
  actual_sku_id bigint null,
  reason varchar(500) not null,
  operator_id bigint null,
  operator_name varchar(64) null,
  create_time datetime null,
  key idx_order_exception (order_id, create_time)
) engine=innodb default charset=utf8mb4 comment='商城订单异常发货审计';

create table mall_order_change_log (
  id bigint auto_increment primary key,
  tenant_id varchar(20) not null,
  order_id bigint not null,
  order_item_id bigint not null,
  before_qty int not null,
  after_qty int not null,
  reason varchar(500) not null,
  operator_id bigint null,
  operator_name varchar(64) null,
  create_time datetime null,
  key idx_mall_order_change (order_id, create_time)
) engine=innodb default charset=utf8mb4 comment='商城履约单数量变更审计';

alter table sale_order
  add column mall_order_id bigint null comment '商城履约单id' after import_batch_id,
  add column warehouse_id bigint null comment '实际发货仓库id' after store_id,
  add column warehouse_shipment_id bigint null comment '仓库出库单id' after mall_order_id,
  add key idx_sale_mall_order (tenant_id, mall_order_id),
  add key idx_sale_warehouse (tenant_id, warehouse_id);

alter table sale_import_batch
  add column skipped_rows int not null default 0 after error_count,
  add column skipped_quantity int not null default 0 after skipped_rows;

insert into sys_menu (
  menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
  menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 9018, '商城履约', 9000, 18, 'mall-order', 'fawrs/mall/index', 1, 0,
       'C', '0', '0', 'fawrs:mallOrder:list', 'shopping', 1, now(), '商城订单匹配、拣货与分批履约'
from dual where not exists (select 1 from sys_menu where menu_id = 9018);

insert into sys_menu (
  menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
  menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 901801, '订单导入', 9018, 1, '', null, 1, 0,
       'F', '0', '0', 'fawrs:mallOrder:import', '#', 1, now(), '导入商城订单和重处理跳过行'
from dual where not exists (select 1 from sys_menu where menu_id = 901801);

insert into sys_menu (
  menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
  menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 901802, '调整未发数量', 9018, 2, '', null, 1, 0,
       'F', '0', '0', 'fawrs:mallOrder:adjust', '#', 1, now(), '调整未发货订单数量'
from dual where not exists (select 1 from sys_menu where menu_id = 901802);

insert into sys_menu (
  menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
  menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 901803, '取消或关闭', 9018, 3, '', null, 1, 0,
       'F', '0', '0', 'fawrs:mallOrder:cancel', '#', 1, now(), '取消未发货订单或关闭未发余量'
from dual where not exists (select 1 from sys_menu where menu_id = 901803);

insert into sys_menu (
  menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
  menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 901804, '异常发货授权', 9018, 4, '', null, 1, 0,
       'F', '0', '0', 'fawrs:warehouse:shipOverride', '#', 1, now(), '填写原因后允许错SKU或超量发货'
from dual where not exists (select 1 from sys_menu where menu_id = 901804);

insert into sys_menu (
  menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
  menu_type, visible, status, perms, icon, create_by, create_time, remark
)
select 9019, 'SKU销量分析', 9000, 19, 'sku-sales', 'fawrs/report/sku', 1, 0,
       'C', '0', '0', 'fawrs:report:sku', 'chart', 1, now(), '货号颜色尺码销量、退货和净销量矩阵'
from dual where not exists (select 1 from sys_menu where menu_id = 9019);

update sys_tenant_package set menu_ids = concat(menu_ids, ',9018')
where package_id = 900001 and find_in_set('9018', menu_ids) = 0;
update sys_tenant_package set menu_ids = concat(menu_ids, ',901801')
where package_id = 900001 and find_in_set('901801', menu_ids) = 0;
update sys_tenant_package set menu_ids = concat(menu_ids, ',901802')
where package_id = 900001 and find_in_set('901802', menu_ids) = 0;
update sys_tenant_package set menu_ids = concat(menu_ids, ',901803')
where package_id = 900001 and find_in_set('901803', menu_ids) = 0;
update sys_tenant_package set menu_ids = concat(menu_ids, ',901804')
where package_id = 900001 and find_in_set('901804', menu_ids) = 0;
update sys_tenant_package set menu_ids = concat(menu_ids, ',9019')
where package_id = 900001 and find_in_set('9019', menu_ids) = 0;

insert into sys_role_menu (role_id, menu_id)
select r.role_id, m.menu_id
from sys_role r
join (
  select 9018 as menu_id union all select 901801 union all select 901802
  union all select 901803 union all select 901804 union all select 9019
) m
where r.del_flag = '0'
  and r.tenant_id <> '000000'
  and r.role_key in ('admin', 'ops')
  and not exists (
    select 1 from (select role_id, menu_id from sys_role_menu) x
    where x.role_id = r.role_id and x.menu_id = m.menu_id
  );

insert into sys_role_menu (role_id, menu_id)
select r.role_id, m.menu_id
from sys_role r
join (select 9018 as menu_id union all select 901804) m
where r.del_flag = '0'
  and r.tenant_id <> '000000'
  and r.role_key = 'warehouse'
  and not exists (
    select 1 from (select role_id, menu_id from sys_role_menu) x
    where x.role_id = r.role_id and x.menu_id = m.menu_id
  );
