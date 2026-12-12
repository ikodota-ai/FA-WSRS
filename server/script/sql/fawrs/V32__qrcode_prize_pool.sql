-- 溯源红包概率奖池（MySQL 5.7）
create table qrcode_prize (
    id              bigint       auto_increment comment '主键',
    tenant_id       varchar(20)  not null comment '租户id',
    activity_id     bigint       not null comment '活动id',
    name            varchar(64)  not null comment '奖项名称',
    amount_type     varchar(10)  not null comment '金额方式(fixed/random)',
    amount_fen      int          null comment '固定金额（分）',
    min_fen         int          null comment '随机最小金额（分）',
    max_fen         int          null comment '随机最大金额（分）',
    probability_bp  int          not null default 0 comment '概率（万分比，普通奖项合计≤10000）',
    total_qty       int          not null default 0 comment '总份数',
    occupied_qty    int          not null default 0 comment '已预占份数（成功/处理中/未知）',
    is_fallback     char(1)      not null default '0' comment '是否保底奖（0否1是）',
    status          char(1)      not null default '0' comment '状态（0正常1停用）',
    sort_no         int          not null default 0 comment '排序',
    create_time     datetime     null,
    update_time     datetime     null,
    primary key (id),
    key idx_qp_activity (tenant_id, activity_id, status),
    key idx_qp_fallback (activity_id, is_fallback)
) engine = innodb default charset = utf8mb4 comment = '活码活动奖项与库存';

alter table qrcode_payment_order
    add column prize_id   bigint      null comment '奖项id' after amount_fen,
    add column prize_name varchar(64) null comment '奖项名称快照' after prize_id,
    add key idx_qpo_prize (prize_id);

alter table qrcode_claim_log
    add column prize_id   bigint      null comment '奖项id' after amount_fen,
    add column prize_name varchar(64) null comment '奖项名称快照' after prize_id;

-- 尚未产生真实资金发放的历史固定/随机规则，统一迁移为“一个保底奖项 + 自动份数”。
-- 已存在奖项的活动不重复迁移；金额仍取原 reward_rule，码量作为初始总份数。
insert into qrcode_prize
    (tenant_id, activity_id, name, amount_type, amount_fen, min_fen, max_fen,
     probability_bp, total_qty, occupied_qty, is_fallback, status, sort_no, create_time, update_time)
select a.tenant_id,
       a.id,
       case json_unquote(json_extract(a.reward_rule, '$.type'))
           when 'fixed' then '固定金额红包'
           else '随机金额红包'
           end,
       json_unquote(json_extract(a.reward_rule, '$.type')),
       case when json_unquote(json_extract(a.reward_rule, '$.type')) = 'fixed'
           then cast(json_extract(a.reward_rule, '$.amountFen') as unsigned) else null end,
       case when json_unquote(json_extract(a.reward_rule, '$.type')) = 'random'
           then cast(json_extract(a.reward_rule, '$.minFen') as unsigned) else null end,
       case when json_unquote(json_extract(a.reward_rule, '$.type')) = 'random'
           then cast(json_extract(a.reward_rule, '$.maxFen') as unsigned) else null end,
       0,
       greatest(
           (select count(*) from qrcode_unique_code c
            where c.activity_id = a.id and c.tenant_id = a.tenant_id
              and c.unique_value is not null and c.unique_value <> ''),
           (select count(*) from qrcode_payment_order o
            where o.activity_id = a.id and o.tenant_id = a.tenant_id and o.status <> 'FAILED')
       ),
       (select count(*) from qrcode_payment_order o
        where o.activity_id = a.id and o.tenant_id = a.tenant_id and o.status <> 'FAILED'),
       '1', '0', 0, now(), now()
from qrcode_activity a
where (a.del_flag = '0' or a.del_flag is null)
  and json_valid(a.reward_rule) = 1
  and json_unquote(json_extract(a.reward_rule, '$.type')) in ('fixed', 'random')
  and not exists (select 1 from qrcode_prize p where p.activity_id = a.id);

update qrcode_activity a
set a.reward_rule = '{"type":"pool","quantityMode":"auto"}',
    a.update_time = now()
where json_valid(a.reward_rule) = 1
  and json_unquote(json_extract(a.reward_rule, '$.type')) in ('fixed', 'random')
  and exists (
      select 1 from qrcode_prize p
      where p.activity_id = a.id
        and p.name in ('固定金额红包', '随机金额红包')
  );
