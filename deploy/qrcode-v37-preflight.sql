-- V37 售后风控中心上线前只读预检；所有结果应为空。
select table_name
from information_schema.tables
where table_schema = database()
  and table_name in (
    'qrcode_risk_config', 'qrcode_risk_recipient', 'qrcode_risk_event',
    'qrcode_risk_alert', 'qrcode_risk_action', 'qrcode_risk_delivery'
  );

-- 若六张表已存在，此查询会列出其全部字段；应先核对是否为残缺或同名人工表。
select table_name, column_name, column_type, is_nullable, column_default
from information_schema.columns
where table_schema = database()
  and table_name in (
    'qrcode_risk_config', 'qrcode_risk_recipient', 'qrcode_risk_event',
    'qrcode_risk_alert', 'qrcode_risk_action', 'qrcode_risk_delivery'
  )
order by table_name, ordinal_position;

select menu_id, menu_name, perms
from sys_menu
where menu_id in (9015, 901501, 901502, 901503);

select table_name, column_name, index_name
from information_schema.statistics
where table_schema = database()
  and table_name in ('qrcode_risk_event', 'qrcode_risk_alert')
  and index_name in ('uk_qre_cycle', 'uk_qra_open_key', 'uk_qra_token_hash');
