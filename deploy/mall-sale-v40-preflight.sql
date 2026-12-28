-- V40 商城补报预检：以下查询预期均返回 0 行。
select 'sale_order' as table_name, 'external_order_no' as object_name, column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_order' and column_name = 'external_order_no'
union all
select 'sale_order', 'external_mch_id', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_order' and column_name = 'external_mch_id'
union all
select 'sale_order', 'external_payload_hash', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_order' and column_name = 'external_payload_hash'
union all
select 'sale_order', 'import_batch_id', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_order' and column_name = 'import_batch_id'
union all
select 'sale_order', 'report_channel', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_order' and column_name = 'report_channel'
union all
select 'sale_order', 'external_sale_time', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sale_order' and column_name = 'external_sale_time'
union all
select 'sys_tenant', 'mall_mch_id', column_name
from information_schema.columns
where table_schema = database() and table_name = 'sys_tenant' and column_name = 'mall_mch_id'
union all
select 'salesperson', 'mall_distribution_id', column_name
from information_schema.columns
where table_schema = database() and table_name = 'salesperson' and column_name = 'mall_distribution_id'
union all
select 'sale_import_batch', 'table', table_name
from information_schema.tables
where table_schema = database() and table_name = 'sale_import_batch'
union all
select 'sale_import_error', 'table', table_name
from information_schema.tables
where table_schema = database() and table_name = 'sale_import_error'
union all
select 'sys_menu', '900501', cast(menu_id as char)
from sys_menu where menu_id = 900501;

select 'sale_order' as table_name, 'uk_order_external' as index_name, index_name as existing_index
from information_schema.statistics
where table_schema = database() and table_name = 'sale_order' and index_name = 'uk_order_external'
union all
select 'salesperson', 'uk_sp_mall_distribution', index_name
from information_schema.statistics
where table_schema = database() and table_name = 'salesperson' and index_name = 'uk_sp_mall_distribution';
