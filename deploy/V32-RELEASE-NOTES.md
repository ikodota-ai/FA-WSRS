# V32 概率奖池发布说明（2026-12-12）

本包包含截至 2026-12-12 的后端、Admin 前端和数据库升级，同时包含此前尚未提交的商品导入、标签打印与下载修复。H5/小程序源码本次没有改动，不需要重新发布。

## 已验证

- 活码领取订单、库存/预算释放、自动保底、概率边界、Schema、支付对账、导入、记录、打印、单件码、溯源生成共 80 项测试通过。
- V32 的 `fixed/random` 旧规则迁移已在 MySQL 5.7 临时数据上验证并回滚。
- 补充验证：关闭领奖后重新开启保留原奖项；仅企业单件码不计入红包溯源码量。
- Admin 改动文件 ESLint 通过，`npm run build:prod` 成功。
- `vue-tsc` 全仓仍有 49 个历史错误；本次二维码相关改动文件无类型错误。
- 后端使用 JDK 17 执行 `mvn -P prod -pl ruoyi-admin -am package -DskipTests` 成功。

## 发布要点

1. 先做 RDS 快照或确认已有可用备份。
2. 执行 `sql/qrcode-v32-preflight.sql`，并结合 `sql/qrcode-v31-preflight.sql`、`sql/qrcode-v26-v30-preflight.sql` 核对历史版本；只补执行实际缺失的迁移，不要重复执行 ALTER。
3. 确认 V29（支付单/领取绑定）和 V31（领奖开关/单件码）所需结构已存在后，执行 `sql/V32__qrcode_prize_pool.sql`。
4. 替换 `ruoyi-admin.jar` 和 Admin `dist`，重启后端并强刷浏览器。
5. 按 `V32-PRIZE-POOL-UPGRADE.md` 验收旧活动迁移、奖项保存、概率合计、自动保底份数和记录奖项列。

当前系统最低红包金额默认是 100 分（1 元）。若要配置 0.1 元保底，先确认微信/企微通道允许，再调整后端环境变量 `FAWRS_INTEGRATION_QRCODE_MIN_REDPACK_FEN`。

本次未执行 git commit 或 git push。
