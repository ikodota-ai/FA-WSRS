# 企业统一开户与服务续费 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** 统一企业开户，并支持按件、包年/包月、不计费三种模式，以及试用、在线续费、线下续期和到期宽限期。

**Architecture:** 以 `sys_tenant` 为企业主数据，以现有 `tenant_billing_config` 扩展商务模式，新增服务价格与期限记录。创建企业通过系统模块扩展点复用同一初始化流程；支付回调按 `order_type` 分流；到期宽限期由后端登录与请求守卫共同执行。

**Tech Stack:** Java 17、Spring Boot、MyBatis-Plus、Sa-Token、MySQL 5.7、Vue 3、TypeScript、Element Plus、Vitest、Maven。

## Global Constraints

- 不修改 `000000`、`952446` 的业务数据；演示清理仍仅限 `990424`。
- 所有 SQL 兼容 MySQL 5.7，使用幂等迁移和预检；不删除已有支付、续费或审计数据。
- 现有企业迁移为 `ITEM`，平台 `000000` 为 `NONE`，现有企业 `trial_used=1`，现有停用企业 `disabled_reason=MANUAL`。
- 默认试用 15 天、续费宽限期 7 天，均可通过平台配置调整。
- 在线支付复用平台微信商户号 Native 扫码；不做 JSAPI、退款、发票和自动合同。
- 不执行 Git commit/push，除非用户另行明确要求。
- 每个任务结束运行对应测试；最终运行 business 测试、相关 admin 测试和生产构建。

---

### Task 1: V46 数据结构与期限纯函数

**Files:**
- Create: `server/script/sql/fawrs/V46__tenant_service_subscription.sql`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/subscription/BillingMode.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/subscription/SubscriptionTermPolicy.java`
- Test: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/subscription/SubscriptionTermPolicyTest.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/billing/domain/TenantBillingConfig.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/billing/domain/PayOrder.java`

**Interfaces:**
- Produces: `BillingMode.ITEM/PERIOD/NONE`。
- Produces: `SubscriptionTermPolicy.nextExpiry(LocalDateTime current, LocalDateTime now, int months)`。
- Produces: `SubscriptionTermPolicy.inGrace(LocalDateTime expiry, LocalDateTime now, int graceDays)`。

- [x] 写期限测试：未到期顺延、过期从 now 起算、试用未到期不损失、宽限边界。
- [x] 运行 `mvn -pl ruoyi-modules/fawrs-business -Dtest=SubscriptionTermPolicyTest test`，确认因类不存在失败。
- [x] 实现枚举、日期策略和 V46 字段/表/菜单迁移。
- [x] 重跑同一测试至通过，并执行 `git diff --check`。

### Task 2: 订阅状态、手动开通与续费记录

**Files:**
- Create: `subscription/domain/TenantServicePlan.java`
- Create: `subscription/domain/TenantRenewalRecord.java`
- Create: `subscription/mapper/TenantServicePlanMapper.java`
- Create: `subscription/mapper/TenantRenewalRecordMapper.java`
- Create: `subscription/TenantSubscriptionService.java`
- Create: `subscription/TenantRenewalService.java`
- Create: `subscription/PlatformSubscriptionController.java`
- Modify: `billing/service/BillingParamService.java`
- Modify: `sales/service/SaleService.java`
- Modify: `sales/service/SaleReturnService.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/TenantRenewalIntegrationTest.java`

**Interfaces:**
- `TenantSubscriptionService.get(String tenantId)` 返回模式、试用、到期和停用原因。
- `TenantSubscriptionService.isItemBilling(String tenantId)`。
- `TenantRenewalService.renew(RenewCommand command)` 返回 `TenantRenewalRecord`。
- `RenewCommand` 包含 `tenantId/changeType/planId/orderNo/months/newExpireTime/amountFen/payChannel/operator/remark/restoreStatus`。

- [x] 写集成测试：`NONE/PERIOD` 报销售不扣件、不产生低余额通知；`ITEM` 保持原行为。
- [x] 写续费测试：线下续期写记录、清缓存、恢复 `EXPIRED`，不自动恢复 `MANUAL`。
- [x] 实现状态读取、模式判断、续费事务和平台接口。
- [x] 运行 `TenantRenewalIntegrationTest` 与 `BillingIntegrationTest`。

### Task 3: 统一开户初始化

**Files:**
- Modify: `server/ruoyi-modules/ruoyi-system/src/main/java/org/dromara/system/service/impl/SysTenantServiceImpl.java`
- Create: `server/ruoyi-modules/ruoyi-system/src/main/java/org/dromara/system/service/TenantCreatedHook.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/platform/FawrsTenantCreatedHook.java`
- Modify: `platform/PlatformTenantService.java`
- Modify: `platform/PlatformTenantController.java`
- Modify: `server/ruoyi-modules/ruoyi-system/src/main/java/org/dromara/system/domain/bo/SysTenantBo.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/UnifiedTenantOnboardingIntegrationTest.java`

**Interfaces:**
- `TenantCreatedHook.afterCreated(SysTenantBo bo, SysTenant tenant)`。
- 开户可选参数：`billingMode/trialDays/accountCount`；未传时使用安全默认值。

- [x] 写测试：原生创建与平台开户都具有默认角色、订阅配置、管理员后缀和 `-1` 用户名额。
- [x] 写测试：`ITEM` 才有件数账户；试用只能初始化一次；代理商配额和范围仍生效。
- [x] 实现创建后扩展点，保证幂等并避免平台服务重复初始化。
- [x] 运行新增测试及 `PlatformApiIntegrationTest`、`DemoModeIntegrationTest`。

### Task 4: 服务价格与在线支付续费

**Files:**
- Create: `subscription/ServicePlanService.java`
- Create: `subscription/ServiceRenewalOrderService.java`
- Create: `subscription/PlatformServicePlanController.java`
- Create: `subscription/EnterpriseSubscriptionController.java`
- Modify: `billing/service/RechargeService.java`
- Modify: `billing/controller/PayNotifyController.java`
- Modify: `integration/pay/PayService.java`（仅在现有接口不足以复用的时候）
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/ServiceRenewalPaymentIntegrationTest.java`

**Interfaces:**
- `ServiceRenewalOrderService.createOrder(String tenantId, Long planId)`。
- `ServiceRenewalOrderService.creditPaid(String orderNo, String transactionId, int amountTotal)`。
- 订单类型：`ITEM_RECHARGE`、`SERVICE_RENEW`。

- [x] 写测试：服务端价格快照、金额不符拒绝、重复回调只延长一次、人工停用不自动恢复。
- [x] 写测试：企业当前订阅、价格列表、订单轮询和平台价格 CRUD 权限。
- [x] 实现服务价格 CRUD、下单、查单和回调分流。
- [x] 运行新增测试与 `RechargeIntegrationTest`、支付回调相关测试。

### Task 5: 到期登录与宽限期守卫

**Files:**
- Modify: `server/ruoyi-admin/src/main/java/org/dromara/web/service/SysLoginService.java`
- Create: `subscription/RenewalModeGuard.java`
- Modify: `server/ruoyi-common/ruoyi-common-security/src/main/java/org/dromara/common/security/config/SecurityConfig.java`（仅在需要注册守卫时）
- Modify: `platform/expiry/TenantExpiryService.java`
- Modify: `identity/service/StoreAuthService.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/TenantRenewGraceIntegrationTest.java`

**Interfaces:**
- `RenewalModeGuard.isRenewalOnly(Long userId, String tenantId)`。
- `RenewalModeGuard.isAllowedRequest(String method, String path)`。

- [x] 写测试：宽限期内可登录和访问续费接口，销售/商品等接口被拒绝；超期禁止登录。
- [x] 写测试：到期巡检只在宽限期后停用并标记 `EXPIRED`；人工停用不进入宽限。
- [x] 实现登录放行、后端路径白名单和巡检阈值；门店端继续立即拦截。
- [x] 运行新增测试与 `TenantExpiryIntegrationTest`。

### Task 6: 平台 Admin 页面

**Files:**
- Modify: `admin/src/views/system/tenant/index.vue`
- Create: `admin/src/views/fawrs/platform/RenewTenantDialog.vue`
- Create: `admin/src/views/fawrs/platform/ServicePlanEditor.vue`
- Modify: `admin/src/views/fawrs/platform/tenantBilling.vue`
- Modify: `admin/src/api/fawrs/platform.ts`
- Create: `admin/src/api/fawrs/subscription.ts`
- Create: `admin/src/views/fawrs/subscription/subscriptionUtils.ts`
- Test: `admin/src/views/fawrs/subscription/subscriptionUtils.test.ts`

- [x] 先写前端期限/模式展示与表单校验测试并确认失败。
- [x] 实现统一新增企业、续费对话框、续费记录、服务价格页和按件企业过滤。
- [x] 将菜单文案通过 V46 SQL 更新为“功能权限套餐”“按件充值档位”“用量与充值”。
- [x] 运行 `npx vitest run` 和 `npm run build:prod`（Node 22）。

### Task 7: 企业续费页与宽限跳转

**Files:**
- Create: `admin/src/views/fawrs/subscription/index.vue`
- Modify: `admin/src/router/index.ts`
- Modify: `admin/src/layout/index.vue`
- Modify: `admin/src/layout/components/Navbar.vue`
- Modify: `admin/src/views/fawrs/billing/index.vue`
- Test: `admin/src/views/fawrs/subscription/subscriptionUtils.test.ts`

- [x] 写测试：试用中、正式、宽限期、已过期、人工停用的文案和可用动作。
- [x] 实现服务与续费页、Native 扫码、订单轮询、线下续费提示和宽限期强制跳转。
- [x] 按模式隐藏件数充值；保留 `ITEM` 原页面。
- [x] 运行全部 admin 测试和生产构建。

### Task 8: 回归、迁移预检与发布产物

**Files:**
- Create: `deploy/subscription-v46-preflight.sql`
- Create: `deploy/V46-DEPLOY.md`
- Modify: `docs/DEMO-990424-ACCOUNTS.md`（如演示账号入口变化）

- [x] 编写预检：当前模式、停用企业、支付单类型、菜单 ID、续费表是否存在。
- [x] 运行 `mvn -pl ruoyi-modules/fawrs-business test` 和 ruoyi-admin 相关全量测试。结果：business 323 项全部通过；ruoyi-admin 全量 348 项中 29 个失败、6 个错误。V46 直接相关的 TenantRenewal/Grace/Expiry、UnifiedTenantOnboarding、ServiceRenewalPayment、Billing、Recharge、PlatformApi 报告均为 0 失败。其余失败集中在 QrcodeClaimOrder、WeworkClaimIntent、QrcodeClaim/Report/Redpack、Notify、MpOauth、SubUser；已确认部分旧测试直接构造“已上报”码但未创建 V36 销售周期、退货未逐码传参、通知仍断言未脱敏 openid。另用 `git archive HEAD` 在 `/tmp` 建立隔离基线并运行同样 8 个测试类，HEAD 与当前工作树逐项均为 29 failures、6 errors，确认不是 V45/V46 代码差异引入；未在本任务中修改这些无关业务断言。
- [x] 运行 Admin 全量测试与构建：16 个测试文件、64 项测试通过，`pnpm build:prod` 成功。
- [x] 生成含 JAR、Admin、V45/V46 SQL、预检和部署说明的发布包及 SHA256：`deploy/out/fawrs-v46-subscription-20261231.tar.gz`（133 MB），SHA256 `8200fa7c233b317cb489a5069f4815a9c10f5de1d29f0fad0156df93b8ce96c0`。
- [x] 汇总未覆盖的真实微信支付、企微 JSAPI 和生产小额支付验证项（见 `deploy/V46-DEPLOY.md` 第 7 节）。
