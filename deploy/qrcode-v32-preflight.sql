-- V32 奖池升级前预检（MySQL 5.7）。
-- V32 的 ALTER TABLE 不是幂等迁移；已存在的列/索引不要重复执行。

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
select a.tenant_id, a.id, a.name, a.status, a.reward_rule,
       (select count(*) from qrcode_unique_code c
        where c.activity_id = a.id
          and c.unique_value is not null and c.unique_value <> '') as trace_code_count
from qrcode_activity a
where json_valid(a.reward_rule) = 1
  and json_unquote(json_extract(a.reward_rule, '$.type')) in ('fixed', 'random')
order by a.tenant_id, a.id;

-- 若 qrcode_prize 已存在，检查每个奖池活动是否恰好一个保底奖项。
select a.tenant_id, a.id, a.name, count(p.id) as prize_count,
       sum(case when p.is_fallback = '1' then 1 else 0 end) as fallback_count
from qrcode_activity a
left join qrcode_prize p on p.activity_id = a.id
where json_valid(a.reward_rule) = 1
  and json_unquote(json_extract(a.reward_rule, '$.type')) = 'pool'
group by a.tenant_id, a.id, a.name;
