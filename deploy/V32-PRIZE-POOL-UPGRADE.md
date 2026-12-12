# V32 概率奖池升级说明

V32 把固定金额、随机区间统一为“奖项”，新增概率、库存、保底和预算联动。由于尚未发生真实领取/发放，存量 `fixed/random` 活动会自动迁移为一个保底奖项，份数模式为 `auto`，金额保持原值。

## 1. 发布前

- 确认当前库已执行 V29（支付单/领取记录）与 V31（单件码）；不要跳过历史版本。
- 使用 RDS 快照或导出完成发布前备份。
- 低峰执行。`qrcode_payment_order`、`qrcode_claim_log` 的 `ALTER TABLE` 可能短暂锁表。
- 先运行 `deploy/qrcode-v32-preflight.sql`。若 `qrcode_prize`、`prize_id/prize_name` 或 `idx_qpo_prize` 已存在，只执行缺失部分，不要整文件重复执行。

## 2. 执行迁移

```bash
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < server/script/sql/fawrs/V32__qrcode_prize_pool.sql
```

迁移内容：

1. 新建 `qrcode_prize`。
2. 给支付单、领取记录增加 `prize_id/prize_name`，给支付单增加奖项索引。
3. 将旧 `fixed/random` 活动转换为单保底奖项；总份数取“码量与非失败支付单数”的较大值，已占用取非失败支付单数。
4. 将这些活动的 `reward_rule` 改为 `{"type":"pool","quantityMode":"auto"}`。

迁移后核对：

```sql
select a.id, a.name, a.reward_rule, p.name, p.amount_type,
       p.amount_fen, p.min_fen, p.max_fen, p.total_qty, p.occupied_qty
from qrcode_activity a
join qrcode_prize p on p.activity_id = a.id
where a.reward_rule like '%"pool"%'
order by a.id, p.sort_no;
```

## 3. 发布顺序

1. 执行 V32 并确认无错误。
2. 替换后端 `ruoyi-admin.jar`，重启 `fawrs-server`。
3. 替换 Admin `dist`，强制刷新浏览器并重新登录。
4. 打开「活码管理 → 活动」，编辑旧活动，确认金额、保底和自动份数正确。

## 4. 业务验收

- 普通奖项可配置固定/随机金额、万分比概率和总份数。
- 每个活动恰好一个保底奖；普通概率合计不超过 100%。
- `auto` 模式下，新生成溯源码后保底份数自动增加；`manual` 模式显示码量差额且总份数不能超过码量。
- 创建支付单时预占奖项库存；明确失败后库存与预算释放，处理中/未知/成功不释放。
- 领取日志、支付对账和导出均显示奖项名称。

系统默认最低红包金额为 `100` 分（1 元）。若运营要配置 `0.1` 元保底，需先确认微信/企微支付通道允许，并调整 `FAWRS_INTEGRATION_QRCODE_MIN_REDPACK_FEN`；否则后台会按系统最低金额拒绝保存。

## 5. 回退

优先回退旧 jar 与 Admin 包，保留 V32 新表、新列和索引；旧版本会忽略它们。不要在存在支付/领取记录时删除 `qrcode_prize` 或奖项快照列。数据库回滚前必须单独评估资金与对账数据。
