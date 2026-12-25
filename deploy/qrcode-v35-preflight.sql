-- V35 领奖归属与企微校验迁移前预检（MySQL 5.7，只读）。
-- 第一个结果集是阻断项：任何 rows 都必须先处理，不得直接执行 V35。
-- COLUMN_EXISTS/TABLE_EXISTS 若出现在“已存在对象”结果集，说明可能已部分执行；
-- 已成功的 ALTER/CREATE 必须跳过，禁止重复 ADD COLUMN。

select 'MENU_ID_CONFLICT' as issue, menu_id, menu_name, perms
from sys_menu
where menu_id = 901304;

select 'COLUMN_ALREADY_EXISTS' as issue, table_name, column_name
from information_schema.columns
where table_schema = database()
  and (
      (table_name = 'salesperson' and column_name in ('wecom_userid', 'wecom_qr_url'))
      or (table_name = 'store' and column_name = 'account_salesperson_id')
      or (table_name = 'qrcode_activity' and column_name in ('wecom_staff_check', 'mall_mode'))
      or (table_name = 'qrcode_unique_code' and column_name in (
          'claim_salesperson_id', 'claim_owner_source',
          'claim_owner_assigned_by', 'claim_owner_assigned_time'))
      or (table_name = 'qrcode_claim_log' and column_name in (
          'claim_salesperson_id', 'wecom_staff_result'))
      or (table_name = 'qrcode_add_intent' and column_name = 'claim_salesperson_id')
      or (table_name = 'qrcode_wework_customer' and column_name in (
          'unionid_enc', 'unionid_hash', 'unionid_appid', 'unionid_fetch_time'))
      or (table_name = 'tenant_wework_config' and column_name = 'open_platform_appid')
  )
order by table_name, column_name;

select 'INDEX_ALREADY_EXISTS' as issue, table_name, index_name as column_name
from information_schema.statistics
where table_schema = database()
  and (
      (table_name = 'qrcode_unique_code' and index_name = 'idx_quc_claim_owner')
      or (table_name = 'qrcode_claim_log' and index_name = 'idx_qcl_claim_owner')
      or (table_name = 'qrcode_wework_customer' and index_name = 'idx_qwwc_unionid_hash')
  )
group by table_name, index_name
order by table_name, index_name;

select 'TABLE_ALREADY_EXISTS' as issue, table_name
from information_schema.tables
where table_schema = database()
  and table_name = 'qrcode_claim_owner_log';

-- 迁移前数据画像：只统计，不修改。BACKFILL 仅适用于 report_operator_type='staff'。
select
    count(*) as total_codes,
    sum(case when c.report_operator_type = 'staff' then 1 else 0 end) as staff_reported_codes,
    sum(case when c.report_operator_type = 'staff' and s.id is not null then 1 else 0 end)
        as reliable_backfill_candidates,
    sum(case when c.report_order_no is not null and c.report_store_id is null then 1 else 0 end)
        as missing_report_store_codes
from qrcode_unique_code c
left join salesperson s
  on s.id = c.report_operator_id
 and s.store_id = c.report_store_id
 and s.tenant_id = c.tenant_id;

-- 支付单现状：存在 PROCESSING/UNKNOWN 时，发布和归属改派都要先核对原支付单。
select tenant_id, status, count(*) as order_count
from qrcode_payment_order
where status in ('PROCESSING', 'UNKNOWN')
group by tenant_id, status;
