-- V42 上线前检查：以下查询在待升级数据库应返回 0 行。
-- 若已有记录，先核对结构是否来自同一版本，不要重复执行 V42。

select table_name, column_name
from information_schema.columns
where table_schema = database()
  and (
    (table_name = 'sale_order'
      and column_name in ('mall_order_id', 'warehouse_id', 'warehouse_shipment_id'))
    or (table_name = 'sale_import_batch'
      and column_name in ('skipped_rows', 'skipped_quantity'))
  )
order by table_name, column_name;

select table_name
from information_schema.tables
where table_schema = database()
  and table_name in (
    'mall_order', 'mall_order_item', 'mall_import_row',
    'warehouse_shipment', 'warehouse_shipment_item',
    'warehouse_shipment_code', 'warehouse_order_exception',
    'mall_order_change_log'
  )
order by table_name;

select menu_id, menu_name, perms
from sys_menu
where menu_id in (9018, 901801, 901802, 901803, 901804, 9019)
order by menu_id;

-- 依赖检查：V40/V41 必须已经执行；本结果集同样应为 0 行。
select expected.table_name, expected.column_name, 'MISSING_V40_V41_DEPENDENCY' as issue
from (
  select 'sale_order' as table_name, 'business_channel' as column_name
  union all select 'sale_import_batch', 'error_count'
  union all select 'store', 'org_type'
  union all select 'sys_tenant', 'mall_mch_id'
) expected
left join information_schema.columns actual
  on actual.table_schema = database()
 and actual.table_name = expected.table_name
 and actual.column_name = expected.column_name
where actual.column_name is null
order by expected.table_name, expected.column_name;
