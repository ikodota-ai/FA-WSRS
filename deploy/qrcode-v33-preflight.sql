-- V33 单码领奖与顾客身份迁移前预检（MySQL 5.7，只读）。
-- 在目标库执行；若已有 V33 对象，不要再重复执行对应 ALTER。

select table_name
from information_schema.tables
where table_schema = database()
  and table_name = 'qrcode_wework_customer';

select table_name, column_name, column_type, is_nullable, column_default
from information_schema.columns
where table_schema = database()
  and (
      (table_name = 'qrcode_wework_bind' and column_name in (
          'customer_id', 'bind_source', 'verified', 'contact_userid', 'last_seen_time'
      ))
      or (table_name = 'qrcode_scan_log' and column_name = 'customer_id')
      or (table_name = 'qrcode_claim_log' and column_name in (
          'bind_id', 'customer_id', 'external_userid_hash'
      ))
      or (table_name = 'qrcode_unique_code' and column_name in (
          'report_merchant_id', 'report_store_id', 'report_operator_type',
          'report_operator_id', 'report_operator_name', 'return_flag',
          'return_time', 'return_order_no'
      ))
  )
order by table_name, column_name;

select table_name, index_name, group_concat(column_name order by seq_in_index) as columns
from information_schema.statistics
where table_schema = database()
  and (
      (table_name = 'qrcode_wework_bind' and index_name = 'idx_qwb_code_user')
      or (table_name = 'qrcode_claim_log' and index_name in (
          'idx_qcl_tenant_user_hash', 'idx_qcl_bind'
      ))
  )
group by table_name, index_name
order by table_name, index_name;

-- 必须为空，或仅显示 menu_id=901303 且 perms=fawrs:qrcode:identity（表示已执行过）。
-- 若 901303 已被其他菜单占用，停止迁移并人工选择新的菜单ID，禁止覆盖。
select menu_id, menu_name, parent_id, perms, status
from sys_menu
where menu_id = 901303
   or perms = 'fawrs:qrcode:identity';

select config_key, config_value
from fawrs_platform_config
where config_key in ('qrcode.claim.min_amount_fen', 'qrcode.claim.ticket_hours');

-- 历史绑定 hash 异常检查：正常应为 0；空值会在 V33 中按 external_userid 回填。
select sum(external_userid_hash is null or external_userid_hash = '') as missing_hash_rows,
       count(*) as total_bind_rows
from qrcode_wework_bind;

-- 同一租户 + external_userid 存在多个 hash 时需人工核查（正常应恒等）。
select tenant_id, external_userid, count(distinct external_userid_hash) as hash_count
from qrcode_wework_bind
where external_userid_hash is not null
group by tenant_id, external_userid
having count(distinct external_userid_hash) > 1;
