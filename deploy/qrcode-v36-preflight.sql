-- V36 执行前结构预检；所有查询预期为空。
-- 若已有同名表/列/索引，先核对迁移历史，不要重复执行 V36。

select table_name, column_name
from information_schema.columns
where table_schema = database()
  and (
    (table_name = 'qrcode_unique_code' and column_name = 'current_cycle_id')
    or (table_name = 'qrcode_payment_order' and column_name = 'cycle_id')
    or (table_name = 'qrcode_claim_log' and column_name = 'cycle_id')
    or (table_name = 'qrcode_add_intent' and column_name = 'cycle_id')
    or (table_name = 'qrcode_scan_log' and column_name = 'cycle_id')
  );

select table_name
from information_schema.tables
where table_schema = database()
  and table_name in ('qrcode_code_cycle', 'sale_return_code', 'qrcode_code_operation_log');

select table_name, index_name
from information_schema.statistics
where table_schema = database()
  and index_name in (
    'uk_qcc_code_cycle', 'uk_qcc_order_qrcode', 'idx_qcc_order',
    'idx_qcc_staff_time', 'idx_qcc_return', 'uk_src_cycle',
    'idx_src_return', 'idx_src_code', 'idx_qcol_code'
  );

select menu_id, menu_name, perms
from sys_menu
where menu_id in (900601, 900602);
