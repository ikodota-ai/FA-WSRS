-- V34 新版商家转账迁移前预检（MySQL 5.7，只读）。

select table_name
from information_schema.tables
where table_schema = database()
  and table_name in ('qrcode_transfer_auth', 'qrcode_payment_event');

select table_name, column_name, column_type, is_nullable, column_default
from information_schema.columns
where table_schema = database()
  and (
      (table_name = 'tenant_wework_config' and column_name in (
          'provider', 'transfer_mode', 'transfer_appid', 'transfer_scene_id',
          'transfer_scene_report', 'merchant_private_key_enc', 'merchant_cert_serial',
          'wechatpay_public_key_id', 'wechatpay_public_key_enc', 'transfer_single_max_fen'
      ))
      or (table_name = 'qrcode_payment_order' and column_name in (
          'mch_id', 'appid', 'transfer_mode', 'channel_status', 'package_info',
          'customer_id', 'authorization_id'
      ))
  )
order by table_name, column_name;

select table_name, index_name, group_concat(column_name order by seq_in_index) as columns
from information_schema.statistics
where table_schema = database()
  and (
      (table_name = 'qrcode_payment_order' and index_name = 'idx_qpo_channel_query')
      or (table_name = 'qrcode_transfer_auth' and index_name in (
          'uk_qwta_out_no', 'idx_qwta_lookup'
      ))
      or (table_name = 'qrcode_payment_event' and index_name in (
          'uk_qwpe_tenant_event', 'idx_qwpe_bill'
      ))
  )
group by table_name, index_name
order by table_name, index_name;

-- 存在以下状态的支付单时，不要切换商户号或收款主体；发布前先核对。
select tenant_id, channel, status, count(*) as order_count
from qrcode_payment_order
where status in ('PROCESSING', 'UNKNOWN')
group by tenant_id, channel, status
order by tenant_id, channel, status;
