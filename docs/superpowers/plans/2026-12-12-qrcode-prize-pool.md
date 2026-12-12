# 溯源红包概率奖池 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 支持多奖项概率、库存、保底和预算联动，同时保持现有固定/随机红包与支付幂等链路。

**Architecture:** 奖项库存独立存表，活动 `rewardRule` 仅保存奖池模式和数量模式；抽奖服务输出奖项与金额，领取订单在同一事务中预占库存和预算。支付失败时按订单奖项快照释放。管理端通过活动详情一次性读写奖项列表。

**Tech Stack:** Spring Boot 3、MyBatis-Plus、MySQL 5.7、Vue 3、TypeScript、Element Plus。

## Global Constraints

- 金额统一使用整数分，概率使用整数万分比。
- 不改变溯源码状态机、企微绑定、支付单号幂等和预算释放语义。
- V32 将老 `fixed/random` 活动统一迁移为单保底奖项；后端保留旧 JSON 解析，兼容漏迁移数据和版本回退。
- 不执行 `git commit`、`git push`。

---

### Task 1: 数据结构与失败测试

**Files:**
- Create: `server/script/sql/fawrs/V32__qrcode_prize_pool.sql`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodePrize.java`
- Modify: `QrcodePaymentOrder.java`、`QrcodeClaimLog.java`
- Test: `QrcodeClaimOrderIntegrationTest.java`

- [x] 先添加奖池领取、库存耗尽和失败释放测试，确认因 `QrcodePrize`/`prizeMapper` 不存在而失败。
- [x] 新增 V32 表和订单/记录奖项字段，更新测试清理 SQL。
- [x] 执行迁移到本地 MySQL 5.7 测试库，并验证 fixed/random 两种旧规则迁移。

### Task 2: 奖项配置与自动份数

**Files:**
- Create: `QrcodePrizeMapper.java`、`QrcodePrizeService.java`
- Modify: `QrcodeActivity.java`、`QrcodeActivityService.java`、`QrcodeController.java`、`QrcodeGenerateService.java`
- Test: `QrcodePrizePoolIntegrationTest.java`

- [x] 验证概率合计、唯一保底、金额下限、库存不得低于已占用。
- [x] 活动创建/编辑事务性保存奖项，详情返回库存统计和码量。
- [x] `auto` 模式按码量重算保底份数；`manual` 模式校验总量不超过码量。
- [x] 生成新码后重算自动保底库存。

### Task 3: 抽奖、预占与失败释放

**Files:**
- Create: `QrcodeRewardDrawService.java`、`QrcodeRewardDecision.java`
- Modify: `QrcodeClaimOrderService.java`、`QrcodeLandingService.java`
- Test: `QrcodePrizeDrawPolicyTest.java`、`QrcodeClaimOrderIntegrationTest.java`

- [x] 用固定随机边界测试普通奖项、耗尽转保底、保底耗尽结束。
- [x] 创建支付单时保存奖项并原子预占；预算不足尝试保底。
- [x] 明确失败释放奖项库存；历史无奖项订单保持原行为。
- [x] 领奖页金额预览兼容奖池。

### Task 4: Admin 奖池配置与记录

**Files:**
- Create: `admin/src/views/fawrs/qrcode/components/PrizePoolEditor.vue`
- Modify: `admin/src/api/fawrs/qrcode.ts`、`admin/src/views/fawrs/qrcode/index.vue`
- Modify: 记录 DTO、`QrcodeRecordService.java`、`ClaimRecordTab.vue`、`PaymentRecordTab.vue`

- [x] 活动表单统一为概率奖池，支持自动/手工份数和奖项编辑；旧规则打开时本地转换为单奖项。
- [x] 展示概率合计、码量差额和奖项库存。
- [x] 领取与支付记录展示奖项名称。
- [x] ESLint 与 Admin 生产构建通过；改动文件无新增 `vue-tsc` 错误。

### Task 5: 回归、打包与部署说明

- [x] 运行奖池、领取订单、支付对账、活码导入/记录/打印相关测试：80 项通过。
- [x] 补充关闭/重开领奖保留奖项、企业单件码不计入溯源码量的回归测试。
- [x] 构建后端 prod jar。
- [x] 执行 `npm run build:prod`。
- [x] 生成部署包和 V32 执行说明；不提交、不推送。
