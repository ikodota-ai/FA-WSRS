-- V43 统一通知中心上线前检查。
-- 第一、二个结果集应为 0 行：表示 V43 尚未执行。
-- 第三个结果集也应为 0 行：表示 V9/V37 等依赖完整。

select table_name, column_name
from information_schema.columns
where table_schema = database()
  and table_name = 'notify_log'
  and column_name in (
    'batch_no', 'principal_type', 'principal_id', 'recipient_name',
    'title', 'content', 'biz_type', 'biz_id', 'link', 'read_time'
  )
order by column_name;

select table_name
from information_schema.tables
where table_schema = database()
  and table_name in (
    'notify_receiver', 'notify_wx_binding', 'notify_subscribe_quota',
    'notify_mp_template', 'notify_bot'
  )
order by table_name;

select expected.table_name, expected.column_name, 'MISSING_V43_DEPENDENCY' as issue
from (
  select 'notify_log' as table_name, 'scene' as column_name
  union all select 'notify_log', 'channel'
  union all select 'qrcode_risk_recipient', 'wecom_userid'
  union all select 'sys_menu', 'perms'
) expected
left join information_schema.columns actual
  on actual.table_schema = database()
 and actual.table_name = expected.table_name
 and actual.column_name = expected.column_name
where actual.column_name is null
order by expected.table_name, expected.column_name;

select menu_id, menu_name, perms
from sys_menu
where menu_id in (901101, 901102)
order by menu_id;
