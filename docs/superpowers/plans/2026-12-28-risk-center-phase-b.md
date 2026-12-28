# 售后风控中心阶段 B Implementation Plan

> 执行状态（2026-12-28）：Task 1–8 已完成代码与本地验证；真实企微、公众号、短信通道仍需测试企业手工验收。

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 对“成功领奖后退货”进行码、店员、门店多维预警，支持冻结领奖/佣金风控、多通道通知、负责人手机一次性链接解冻和完整审计。

**Architecture:** V37 新增风险配置、负责人、事件、预警、操作和投递表。退货事务内写入事件并按维度归并预警；领奖创建支付单前由统一守卫检查码冻结和店员新周期拦截。通知由定时任务在事务外重试，手机链接只保存随机 token 的 SHA-256 哈希。

**Tech Stack:** Java 17、Spring Boot 3、MyBatis-Plus、MySQL 5.7、Sa-Token、Vue 3、Element Plus、UniApp H5/小程序。

## Global Constraints

- 不重复执行已上线的 V36；本阶段使用 V37，迁移前必须运行预检。
- 金额和敏感身份不进入风险通知；公开手机页不得返回 openid、完整手机号或顾客标识。
- 通知失败不得回滚退货、事件或冻结状态；支付处理中的订单不被风险任务中断。
- 码冻结只暂停领奖，不禁止销售上报；店员 `BLOCK_NEW_CLAIMS` 只拦截预警后新上报的周期。
- 风险配置是企业级配置；商家/门店默认无风险菜单，数据查询仍沿用现有 `UserScope`。
- 不操作正式租户 `952446` / `baotuxiong` 的业务测试数据，不切换真实支付或微信凭证。
- 未经用户明确要求，不提交、不推送代码，不创建生产部署包。

---

### Task 1: V37 数据结构、菜单和领域模型

**Files:**
- Create: `server/script/sql/fawrs/V37__after_sales_risk_center.sql`
- Create: `deploy/qrcode-v37-preflight.sql`
- Create: `org/dromara/fawrs/risk/domain/QrcodeRiskConfig.java`、`QrcodeRiskRecipient.java`、`QrcodeRiskEvent.java`、`QrcodeRiskAlert.java`、`QrcodeRiskAction.java`、`QrcodeRiskDelivery.java`
- Create: corresponding six mapper interfaces under `risk/mapper`

**Interfaces:**
- Produces: `QrcodeRiskAlert.STATUS_OPEN/RELEASED`, `TYPE_CODE/STAFF/STORE`, `ACTION_NOTIFY/FREEZE_CODE_CLAIM/FREEZE_STAFF_COMMISSION/BLOCK_NEW_CLAIMS`.
- Produces: unique `qrcode_risk_event.uk_qre_cycle(cycle_id)` and `qrcode_risk_alert.uk_qra_open_key(open_key)`.

- [ ] **Step 1: 写预检并确认对象不存在**

预检查询 `information_schema.tables/columns`，只列出六张风险表及 V37 菜单 `9015`、`901501`、`901502`、`901503`；不执行 DDL。

- [ ] **Step 2: 编写 MySQL 5.7 迁移**

表使用 `bigint auto_increment`、`varchar(20)` 租户、`datetime`、`utf8mb4`；不使用 CHECK、函数索引或部分索引。菜单挂到 `9000`，权限分别为 `fawrs:risk:list`、`fawrs:risk:handle`、`fawrs:risk:config`、`fawrs:risk:recipient`。仅企业 `admin` 角色和套餐 `900001` 自动补权，不默认授给商家/店长/店员。

- [ ] **Step 3: 编译领域层**

Run: `cd server && mvn -pl ruoyi-modules/fawrs-business -am -DskipTests compile`

Expected: BUILD SUCCESS。

---

### Task 2: 风险规则与窗口策略（TDD）

**Files:**
- Create: `risk/service/RiskPolicy.java`
- Test: `src/test/java/org/dromara/fawrs/risk/RiskPolicyTest.java`

**Interfaces:**
- Produces: `RiskPolicy.Window`、`RiskPolicy.actions(String)`、`RiskPolicy.validate(QrcodeRiskConfig)`、`RiskPolicy.windowStart(LocalDateTime, Integer, LocalDateTime)`。

- [ ] **Step 1: 写失败测试**

覆盖：默认阈值 2/2/5、店员 30 天、门店默认关闭；阈值必须 1–100；动作不能包含其他维度的冻结项；`days=0` 时从上次解除时间开始，没有解除时间则不设下界；`days=30` 时取 `now.minusDays(30)` 与上次解除时间的较晚者。

- [ ] **Step 2: 运行并确认 RED**

Run: `cd server && mvn -pl ruoyi-modules/fawrs-business -am -Dtest=RiskPolicyTest -Dsurefire.failIfNoSpecifiedTests=false test`

Expected: 编译失败，`RiskPolicy` 不存在。

- [ ] **Step 3: 最小实现并跑绿**

使用不可变 `Set<String>` 解析逗号配置，所有金额无关；非法配置抛出 `ServiceException`。

---

### Task 3: 退货事件归并、预警和解除（TDD）

**Files:**
- Create: `risk/service/RiskEvaluationService.java`、`RiskAlertService.java`、`risk/service/RiskTokenService.java`
- Modify: `qrcode/service/QrcodeReturnService.java`
- Test: `RiskEvaluationServiceTest.java`、`RiskTokenServiceTest.java`、`QrcodeReturnServiceTest.java`

**Interfaces:**
- Consumes: `QrcodeCodeCycle`、`SaleOrder`、`SaleReturnOrder`、成功 `QrcodePaymentOrder`。
- Produces: `recordPaidReturn(...)`；`releaseByAdmin(alertId, reason, operator)`；`releaseByToken(rawToken, reason, ip, userAgent)`；`issueHandleLink(alertId)`。

- [ ] **Step 1: 写失败测试**

覆盖：同一周期不重复产生事件；码第 2 次已付款退货生成 `CODE` 预警；店员 30 天内第 2 次生成 `STAFF` 预警；已有 OPEN 预警只追加证据不重复建单；解除后旧事件不再计数，新事件重新计数；token 只存 SHA-256、过期/已用/不存在均拒绝；解除原因必填。

- [ ] **Step 2: 确认 RED 后实现**

事件和预警在退货事务内写入；`open_key=tenant:type:target` 保证同一维度最多一个 OPEN，解除时置空。预警保存动作快照。管理端和手机端解除写同一 `qrcode_risk_action` 审计。

- [ ] **Step 3: 接入已付款退货**

`QrcodeReturnService` 仅在 `paid=true` 且成功支付单存在时调用风险记录；未付款退货只恢复码，不生成“成功领奖后退货”事件。

---

### Task 4: 领奖守卫（TDD）

**Files:**
- Create: `risk/service/QrcodeRiskGuard.java`
- Modify: `qrcode/service/QrcodeLandingService.java`、`qrcode/service/QrcodeClaimOrderService.java`
- Test: `QrcodeRiskGuardTest.java`

**Interfaces:**
- Produces: `assertClaimAllowed(QrcodeUniqueCode code, QrcodeCodeCycle cycle)`。

- [ ] **Step 1: 失败测试覆盖三条规则**

码 OPEN + `FREEZE_CODE_CLAIM` 拒绝；店员 OPEN + `BLOCK_NEW_CLAIMS` 仅当 `cycle.reportTime >= alert.createTime` 拒绝；仅冻结佣金或预警前已上报周期允许。

- [ ] **Step 2: 实现并接入预检、创建支付单前**

错误文案不暴露阈值和顾客信息；数据库查询均带租户条件。创建支付单前的检查是最终服务端防线。

---

### Task 5: 通知、短信升级与投递审计（TDD）

**Files:**
- Create: `risk/service/RiskNotificationService.java`、`risk/job/RiskNotificationJob.java`
- Modify: `notify/service/NotifyService.java`、`qrcode/service/WeworkApiClient.java`
- Test: `RiskNotificationServiceTest.java`

**Interfaces:**
- Produces: `dispatchPending()`、`escalateSms()`；`NotifyService.sendDirect(...)` 返回投递结果。

- [ ] **Step 1: 失败测试**

覆盖：无负责人时只保留站内预警；企微/公众号/短信逐人逐通道记录失败且不抛异常；超过配置分钟仍未解除时只升级一次短信；`smsEscalationMinutes=0` 不升级。

- [ ] **Step 2: 实现**

定时任务每 60 秒最多处理 100 条；通知链接使用随机 token，不包含业务 ID。企微使用应用文本消息，公众号/短信复用现有 provider 和 `notify_log`。

---

### Task 6: 管理 API 与权限

**Files:**
- Create: `risk/controller/RiskController.java`、`risk/dto/RiskViews.java`、`risk/service/RiskQueryService.java`
- Modify: `server/ruoyi-admin/src/main/resources/application.yml`

**Interfaces:**
- `GET/PUT /fawrs/risk/config`
- `GET/POST/PUT/DELETE /fawrs/risk/recipients`
- `GET /fawrs/risk/alerts`、`GET /fawrs/risk/alerts/{id}`
- `POST /fawrs/risk/alerts/{id}/release`、`POST /fawrs/risk/alerts/{id}/link`
- `GET/POST /fawrs/risk/handle/{token}` 为公开手机页，加入 security excludes。

- [ ] **Step 1: 实现 DTO 和服务端校验**

列表支持类型、状态、目标关键字、日期和分页；详情返回脱敏目标、关联退货、投递和审计。规则和负责人仅允许全部商家数据范围的企业管理员/授权子账号；预警查询和解除按 `merchantId/storeId` 套用 `UserScope`。

- [ ] **Step 2: 编译并运行风险测试**

Run: `cd server && mvn -pl ruoyi-modules/fawrs-business -am -Dtest='Risk*Test,QrcodeReturnServiceTest,QrcodeRiskGuardTest' -Dsurefire.failIfNoSpecifiedTests=false test`

Expected: 0 failures、0 errors。

---

### Task 7: Admin 风险中心与手机解冻页

**Files:**
- Create: `admin/src/api/fawrs/risk.ts`
- Create: `admin/src/views/fawrs/risk/index.vue`、`riskUtils.ts`、`riskUtils.test.ts`
- Modify: `application.yml` only for public path; no UniApp changes

- [ ] **Step 1: 工具函数 RED/GREEN**

测试动作文案、类型/状态文案、阈值校验和空动作处理。

- [ ] **Step 2: 实现页面**

三个区域：预警列表与详情、三维规则表单、负责人管理。详情展示证据时间线、通知投递、审计和“生成手机处理链接”；解除必须填写原因。无权限按钮使用既有 `v-hasPermi`。

- [ ] **Step 3: 验证**

Run: `cd admin && npx vitest run src/views/fawrs/risk && npm run build:prod`

Expected: 测试通过、生产构建成功。

---

### Task 8: 全量回归与交付说明

**Files:**
- Modify: `docs/API.md`、`docs/DATA-DICTIONARY.md`（仅追加本阶段接口和表说明）
- Create: `deploy/qrcode-v37-preflight.sql` 使用说明追加到发布说明

- [ ] **Step 1: 后端回归**

运行风险、退货、领奖和售后相关测试，再运行模块全量测试；记录任何与本次无关的既有失败。

- [ ] **Step 2: 前端与门店回归**

`admin` 全量 Vitest 和 `build:prod`；`app` 的 `type-check`、`build:h5`、`build:mp-weixin`。本阶段不改变店员端页面。

- [ ] **Step 3: MySQL 5.7 迁移验证**

在可用的 MySQL 5.7 测试库执行 V1→V37 和 OEM 种子；确认菜单、表和索引存在。不得连接或修改生产 RDS。

- [ ] **Step 4: 输出部署顺序**

先备份并运行 V37 预检/迁移，再部署后端和 Admin；无需重新发布门店小程序。真实企微、公众号和短信通道仍需测试企业手工验收。

## Self-Review

- 规格中的码/店员/门店规则、通知升级、手机 token、审计、领奖拦截和数据权限均有任务覆盖。
- 本阶段不实现佣金、定位、商城补报或自动商城 API。
- `alertId`、`cycleId`、`targetId`、`openKey`、`rawToken/tokenHash` 在任务间保持一致。
