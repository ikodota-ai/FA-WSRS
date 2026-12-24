-- V32 奖池迁移后核对（MySQL 5.7，只读）。
-- 仅在 V32 执行完成后运行。

select table_name
from information_schema.tables
where table_schema = database()
  and table_name = 'qrcode_prize';

select table_name, column_name, column_type
from information_schema.columns
where table_schema = database()
  and ((table_name = 'qrcode_payment_order' and column_name in ('prize_id', 'prize_name'))
    or (table_name = 'qrcode_claim_log' and column_name in ('prize_id', 'prize_name')))
order by table_name, column_name;

select index_name
from information_schema.statistics
where table_schema = database()
  and table_name = 'qrcode_payment_order'
  and index_name = 'idx_qpo_prize'
group by index_name;

select a.tenant_id, a.id, a.name, a.status, count(p.id) as prize_count,
       sum(case when p.is_fallback = '1' then 1 else 0 end) as fallback_count,
       sum(p.total_qty) as total_qty,
       sum(p.occupied_qty) as occupied_qty
from qrcode_activity a
left join qrcode_prize p on p.activity_id = a.id
where json_valid(a.reward_rule) = 1
  and json_unquote(json_extract(a.reward_rule, '$.type')) = 'pool'
group by a.tenant_id, a.id, a.name, a.status
order by a.tenant_id, a.id;

-- 正常应为 0 行；若仍有 fixed/random，说明对应旧活动未被 V32 迁移或 JSON 金额字段异常。
select tenant_id, id, name, reward_rule
from qrcode_activity
where json_valid(reward_rule) = 1
  and json_unquote(json_extract(reward_rule, '$.type')) in ('fixed', 'random')
order by tenant_id, id;
