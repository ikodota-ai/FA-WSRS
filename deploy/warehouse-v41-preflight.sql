-- V41 仓库发货/退货预检：以下查询预期均返回 0 行。
select 'store' as table_name, 'org_type' as object_name, column_name
from information_schema.columns
where table_schema = database() and table_name = 'store' and column_name = 'org_type'
union all
select 'sale_order', 'business_channel', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_order' and column_name = 'business_channel'
union all
select 'sale_order', 'report_operator_type', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_order' and column_name = 'report_operator_type'
union all
select 'sale_order', 'report_operator_id', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_order' and column_name = 'report_operator_id'
union all
select 'sale_order', 'report_operator_name', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_order' and column_name = 'report_operator_name'
union all
select 'sale_return_order', 'operator_type', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_return_order' and column_name = 'operator_type'
union all
select 'sale_return_order', 'operator_id', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_return_order' and column_name = 'operator_id'
union all
select 'sale_return_order', 'operator_name', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_return_order' and column_name = 'operator_name'
union all
select 'sys_menu', '9017', cast(menu_id as char) from sys_menu where menu_id = 9017
union all
select 'sys_menu', '901701', cast(menu_id as char) from sys_menu where menu_id = 901701
union all
select 'sys_menu', '901702', cast(menu_id as char) from sys_menu where menu_id = 901702
union all
select 'sys_menu', '901703', cast(menu_id as char) from sys_menu where menu_id = 901703
union all
select 'sys_menu', '901704', cast(menu_id as char) from sys_menu where menu_id = 901704;

select 'store' as table_name, 'idx_store_org_type' as index_name, index_name as existing_index
from information_schema.statistics
where table_schema = database() and table_name = 'store' and index_name = 'idx_store_org_type'
union all
select 'sale_order', 'idx_order_channel_date', index_name
from information_schema.statistics
where table_schema = database() and table_name = 'sale_order' and index_name = 'idx_order_channel_date';
