-- V32 奖池升级前预检（MySQL 5.7）。
-- V32 的 ALTER TABLE 不是幂等迁移；已存在的列/索引不要重复执行。

select req.table_name,
       case when t.table_name is null then 'MISSING' else 'OK' end as baseline_state
from (
    select 'qrcode_activity' as table_name
    union all select 'qrcode_unique_code'
    union all select 'qrcode_payment_order'
    union all select 'qrcode_claim_log'
) req
left join information_schema.tables t
  on t.table_schema = database() and t.table_name = req.table_name
order by req.table_name;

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

-- 待迁移的旧 fixed/random 活动；执行 V32 后应只剩 JSON 非法或缺少金额字段的异常数据。
-- 若此段报 qrcode_activity/qrcode_unique_code 不存在，说明 V26～V31 基线未完成，先不要执行 V32。
select a.tenant_id, a.id, a.name, a.status, a.reward_rule,
       (select count(*) from qrcode_unique_code c
        where c.activity_id = a.id
          and c.unique_value is not null and c.unique_value <> '') as trace_code_count
from qrcode_activity a
where json_valid(a.reward_rule) = 1
  and json_unquote(json_extract(a.reward_rule, '$.type')) in ('fixed', 'random')
order by a.tenant_id, a.id;

-- qrcode_prize 由 V32 正式迁移创建，迁移前不能在任何 SELECT/JOIN 中直接引用。
-- V32 执行完成后，请改跑 qrcode-v32-postcheck.sql 核对奖项、份数和保底奖。
