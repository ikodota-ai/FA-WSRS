# 店员佣金 Phase C Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在不追溯历史销售的前提下，为每枚新上报溯源码生成唯一归属店员的吊牌价比例佣金，并完成账期、风控冻结、退货冲正/追回、线下与微信付款、管理端和员工端查询。

**Architecture:** 新增独立 `commission` 业务包和 V38 表。正向佣金以 `cycle_id` 幂等，退货生成取消或追回；付款单与顾客 `qrcode_payment_order` 完全分离。销售上报和逐码退货在现有事务内调用佣金服务，账期/冻结/对账由定时任务推进。管理端使用 RuoYi 菜单权限，门店端只允许店员查看本人数据。

**Tech Stack:** Java 17、Spring Boot 3、MyBatis-Plus、MySQL 5.7、Sa-Token、Vue 3/Element Plus、uni-app、JUnit 5/Mockito、微信支付 APIv3。

## Global Constraints

- 金额数据库字段使用 `bigint` 分；吊牌价仍使用 `decimal(12,2)`，计算禁止浮点。
- 默认比例 `5.00%`、账期 `7` 天；新功能默认 `enabled=0`，避免未确认时自动产生负债。
- 只归 `qrcode_code_cycle.report_salesperson_id`，不使用销售单上的其他业绩店员。
- 一个周期最多一条正向佣金；上线前历史单不补造。
- 状态固定为 `PENDING / AVAILABLE / FROZEN / PAYING / PAID / CANCELLED`。
- 付款前退货取消；付款后退货保留 `PAID` 并生成追回；后续可结算佣金和线下收回优先冲减。
- `PAYING` 或存在 `PROCESSING/UNKNOWN` 付款单时禁止退货、重复付款和换通道。
- 权限为 `fawrs:commission:list/config/payout/export`；仅企业管理员或授权企业内部子账号，不默认授予商家/门店。
- 店员接口必须校验 `identity=staff` 且 `salespersonId` 来自登录态，不能接受客户端传入的店员 ID。
- 微信收款 openid 必须由 `uni.login` 的一次性 code 经微信服务端换取，禁止信任客户端直接提交。
- 迁移版本为 `V38`；先提供预检 SQL，不改已执行的 V36/V37。
- 不自动提交、推送或部署；完成后只汇报测试结果和部署文件。

---

### Task 1: V38 Schema, Defaults and Permissions

**Files:**
- Create: `server/script/sql/fawrs/V38__staff_commission.sql`
- Create: `deploy/commission-v38-preflight.sql`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/commission/domain/StaffCommissionConfig.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/commission/domain/StaffCommissionRecord.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/commission/domain/StaffCommissionRecovery.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/commission/domain/StaffCommissionDeduction.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/commission/domain/StaffPayoutOrder.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/commission/domain/StaffPayoutItem.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/commission/domain/StaffReceiveBinding.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/commission/domain/StaffPayoutEvent.java`
- Create: matching `commission/mapper/*Mapper.java`

**Interfaces:**
- Produces: constants on `StaffCommissionRecord`, `StaffPayoutOrder`, `StaffCommissionRecovery`, `StaffReceiveBinding` used by later tasks.
- Produces: `StaffCommissionConfig.defaults(String tenantId)`.

- [x] Write preflight queries for every table and menu ID `9016,901601..901604`; expected empty before migration.
- [x] Create tables with tenant and idempotency indexes: `uk_scr_cycle(cycle_id)`, `uk_scr_recovery_commission` on recovery, `uk_scd_recovery_commission(recovery_id,commission_id)`, `uk_spo_no(payout_no)`, `uk_spi_commission(commission_id)`, `uk_srb_staff_app(tenant_id,salesperson_id,appid)`, `uk_srb_openid(tenant_id,appid,openid_hash)`.
- [x] Insert menu `9016 佣金中心` under `9000`, buttons `901601 list`, `901602 config`, `901603 payout`, `901604 export`; append to package `900001` and tenant `admin` roles using `not exists`.
- [x] Initialize `StaffCommissionConfig` with `enabled=0`, `rate=5.00`, `settleDays=7`, `channels=OFFLINE_WECHAT`, and null WeChat scene.
- [x] Apply the migration to a disposable local MySQL 5.7 database and query `information_schema` to verify all tables/columns/indexes.

### Task 2: Calculation, Reporting and Return State Machine

**Files:**
- Create: `commission/service/CommissionAmountCalculator.java`
- Create: `commission/service/StaffCommissionService.java`
- Create: `commission/mapper/StaffCommissionRecordMapper.java` row-lock methods
- Test: `src/test/java/org/dromara/fawrs/commission/CommissionAmountCalculatorTest.java`
- Test: `src/test/java/org/dromara/fawrs/commission/StaffCommissionServiceTest.java`
- Modify: `qrcode/service/QrcodeReportService.java`
- Modify: `qrcode/service/QrcodeReturnService.java`

**Interfaces:**
- Consumes: `QrcodeCodeCycle`, `SaleOrder`, `SaleOrderItem`, `SaleReturnOrder`.
- Produces:
  - `int calculateFen(BigDecimal tagPrice, BigDecimal ratePercent)`
  - `void onReported(SaleOrder order, SaleOrderItem item, QrcodeCodeCycle cycle, LocalDateTime now)`
  - `void assertReturnAllowed(Long cycleId)`
  - `void onReturned(QrcodeCodeCycle cycle, SaleReturnOrder returnOrder, boolean customerRewardPaid, LocalDateTime now)`

- [x] RED calculator tests: `199.00 @ 5.00% = 995`, `10.01 @ 5.00% = 51` (50.05 fen rounds up), null/negative price rejected.
- [x] RED service tests: disabled/no staff/no cycle report creates nothing; enabled creates one `PENDING` snapshot with staff/store/merchant/product and expected date; duplicate cycle is idempotent.
- [x] RED return tests: pending/available/frozen becomes `CANCELLED`; paying throws; paid leaves `PAID` and creates outstanding recovery; repeated return does not duplicate recovery.
- [x] Implement with conditional updates and row locks. Wire `onReported` immediately after `cycleService.createForReport`; wire return check before cycle update and `onReturned` after cycle status update.
- [x] Run targeted tests and existing `QrcodeCycleServiceTest`, `QrcodeReturnServiceTest`, `SaleReturnServiceTest`.

### Task 3: Settlement, Risk Freeze, Recovery Deduction and Balances

**Files:**
- Create: `commission/service/CommissionSettlementService.java`
- Create: `commission/job/CommissionSettlementJob.java`
- Create: `commission/dto/StaffCommissionBalance.java`
- Modify: record/recovery/deduction mappers with locked balance queries as needed.
- Test: `StaffCommissionSettlementServiceTest.java`

**Interfaces:**
- Produces: `StaffCommissionBalance balance(String tenantId, Long staffId)`, `void refreshTenant(String tenantId, LocalDateTime now)`, `void registerOfflineRecovery(Long recoveryId, int amountFen, String requestNo, String transactionNo, String voucherUrl, String remark, Long operatorId, String operatorName, LocalDateTime now)`.

- [x] RED tests: due pending becomes available; open staff freeze makes/fixes `FROZEN`; release plus due time restores available; future record returns to pending; available new commission deducts oldest open recovery and creates deduction; offline recovery supports partial amount and idempotent request number.
- [x] Implement balance as pending, availableNet, frozen, paid, recoveryOutstanding and withdrawable=`max(availableNet-recoveryOutstanding,0)`; never subtract pending.
- [x] Add scheduled refresh every 60 seconds with `TenantHelper.ignore`, explicit tenant predicates and one-tenant failure isolation.
- [x] Remove the V37 “阶段 C 生效” warning from `admin/src/views/fawrs/risk/index.vue`; replace with actual behavior copy.

### Task 4: Admin Config, Ledger, Recovery and Offline Payout APIs

**Files:**
- Create: `commission/controller/CommissionController.java`
- Create: `commission/service/CommissionQueryService.java`
- Create: `commission/service/CommissionPayoutService.java`
- Create: `commission/dto/CommissionPayoutBody.java`
- Create: `commission/dto/CommissionOfflineRecoveryBody.java`
- Create: `commission/dto/CommissionRecordView.java`
- Create: `commission/dto/CommissionExportView.java`
- Test: `CommissionPayoutServiceTest.java`, `CommissionControllerPermissionTest.java`

**Interfaces:**
- Endpoints under `/fawrs/commission`: `GET/PUT /config`, `GET /records`, `GET /recoveries`, `GET /payouts`, `POST /recoveries/{id}/offline`, `POST /payouts/offline`, `GET /export`.
- Produces: `StaffPayoutOrder createOffline(...)`; one request number can only succeed once.

- [x] RED payout tests: selected records must be available and belong to same tenant/staff; total cannot exceed withdrawable; order+items+record `PAYING` are atomic; confirming offline success marks records `PAID`; duplicate `requestNo` returns original order without double payment.
- [x] Enforce enterprise-wide scope for every endpoint and exact `@SaCheckPermission` values.
- [x] Implement filtered page by staff/store/order/status/date and Excel export using `ExcelUtil`.
- [x] Run controller permission and service tests.

### Task 5: Staff Mini-Program Binding and Store-End APIs

**Files:**
- Create: `commission/controller/StoreCommissionController.java`
- Create: `commission/service/StaffReceiveBindingService.java`
- Create: `commission/service/StaffWxIdentityClient.java`
- Create: `commission/service/WechatOpenStaffWxIdentityClient.java`
- Create: `commission/dto/StaffCommissionMyView.java`
- Test: `StaffReceiveBindingServiceTest.java`, `StoreCommissionControllerTest.java`
- Modify: `wechatopen/service/WechatOpenService.java` only to expose authorizer appid and code-session exchange support.

**Interfaces:**
- Endpoints under `/store-api/commission`: `GET /summary`, `GET /records`, `GET /payouts`, `GET /binding`, `POST /bind-wx`.
- Produces: `StaffWxIdentityClient.Identity exchange(String tenantId, String jsCode)` returning `appid/openid`.

- [x] RED tests: non-staff gets 403; query always uses login salesperson; blank code rejected; exchanged appid must equal configured `transferAppid`; openid encrypted and hashed; same openid cannot bind another staff.
- [x] Implement binding with `uni.login` code only; H5 without mini-program code receives a clear “请在企业小程序中绑定” message.
- [x] Return records with order/product/tag price/rate/estimated date/status and recovery/deduction display fields; do not return openid ciphertext/hash.

### Task 6: Independent WeChat Staff Transfer and Reconciliation

**Files:**
- Create: `commission/service/StaffWxTransferGateway.java`
- Create: `commission/service/StaffWxPayoutService.java`
- Create: `commission/service/StaffPayoutCallbackService.java`
- Create: `commission/controller/StaffPayoutCallbackController.java`
- Create: `commission/job/StaffPayoutReconciliationJob.java`
- Modify: `commission/controller/CommissionController.java` with `POST /payouts/wx`, `POST /payouts/{id}/sync`.
- Test: `StaffWxPayoutServiceTest.java`, `StaffPayoutCallbackServiceTest.java`

**Interfaces:**
- Uses existing `WxPayV3Client`, `WxPayV3Signer`, `TenantWeworkConfigService` certificate/decryption methods.
- Merchant bill prefix `SP`; callback `/fawrs/commission/wx-transfer/callback/{tenantId}`.
- Produces: `send`, `sync`, `handleCallback`; customer `QrcodePaymentOrder` remains untouched.

- [x] RED tests: missing binding/scene/config blocks before request; `PROCESSING/UNKNOWN` blocks resend and channel switch; definite failure restores records to available/frozen; success validates amount/appid/mchId and marks paid; duplicate callback event is idempotent; callback cannot target customer payment order.
- [x] Implement create-commit/send-after-commit or equivalent no external HTTP inside row-lock transaction. Store request/channel state and next query time.
- [x] Add scheduled query for `PROCESSING/UNKNOWN`; preserve same `out_bill_no` on every retry/query.
- [x] Run all qrcode payment tests to prove no regression.

### Task 7: Admin Commission Center UI

**Files:**
- Create: `admin/src/api/fawrs/commission.ts`
- Create: `admin/src/views/fawrs/commission/index.vue`
- Create: `admin/src/views/fawrs/commission/commissionUtils.ts`
- Test: `admin/src/views/fawrs/commission/commissionUtils.test.ts`

- [x] Add tabs: 佣金台账、追回管理、付款单、佣金设置.
- [x] Ledger filters and columns show staff/store/order/product/tag amount/rate/commission/status/expected date; payout action supports selecting available records and one enabled channel.
- [x] Recovery tab shows outstanding, offline recovery form with request number/transaction/voucher/remark.
- [x] Payout tab shows channel/status/channel order/failure and manual sync; unknown states disable repeat payment.
- [x] Config form validates rate `0–100` with at most two decimals, settle days `0–90`, enabled channels, and independent staff transfer scene ID.
- [x] Run focused Vitest, `npm run build:prod`, and type/editor checks available in the project.

### Task 8: Employee “My Commission” Page and Full Verification

**Files:**
- Create: `app/src/api/commission.ts`
- Create: `app/src/pages/commission/index.vue`
- Modify: `app/src/pages/my/index.vue`, `app/src/pages.json`
- Modify: `server/script/sql/fawrs` OEM/default-role seed source if generated separately.
- Create: `deploy/out/fawrs-v38-20261228/sql/V38__staff_commission.sql` and deployment notes after all tests pass.

- [x] Add staff-only entry in “我的”; non-staff does not see it.
- [x] Page shows five balance cards, status tabs/list, expected settlement, return/reversal information, payout records, and WeChat binding button using `uni.login({ provider: 'weixin' })` under MP-WEIXIN.
- [x] Run `npm run type-check`, `npm run build:h5`, and `npm run build:mp-weixin` with Node 22.
- [x] Run `mvn -DskipTests=false test` at server root; investigate only failures related to this change and report unrelated baseline failures separately.
- [x] Reapply V38 to a fresh disposable MySQL 5.7 schema, verify menu/role/package SQL, then regenerate OEM empty-database seeds using the project’s existing script.
- [x] Inspect `git diff` for secrets, generated artifacts and the three pre-existing untracked documents; do not stage them.

## Self-Review

- Spec §7.1 → Tasks 1–2 and 7.
- Spec §7.2 → Tasks 2–3 and 8.
- Spec §7.3 → Tasks 2–4 and 7.
- Spec §7.4 → Tasks 4, 6 and 7.
- Spec §7.5 → Tasks 5 and 8.
- Risk freeze and permission isolation → Tasks 3–5.
- MySQL 5.7, idempotency, audit, no historical backfill → Tasks 1–6 and 8.
- Customer red-packet independence → Task 6 regression requirement.
