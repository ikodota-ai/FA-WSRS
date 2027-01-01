# Admin Regression Audit Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 消除企业开户、续费、收费配置和核心导航中的隐藏校验、错误禁用、断链及接口契约错误，并建立可重复的真实页面冒烟验证。

**Architecture:** 以真实用户操作路径为主，后端集成测试验证事务和账号规则，前端工具测试验证请求与边界，浏览器冒烟验证对话框渲染、可见校验和导航。静态扫描只用于发现候选问题，所有候选必须回到源码或真实页面确认。

**Tech Stack:** Vue 3、Element Plus、Vitest、Spring Boot、JUnit 5、MySQL、Playwright CLI。

## Global Constraints

- 不修改 `000000`、`952446` 的正式业务数据；浏览器写操作只允许在本地 `fawrs_test` 或专用测试企业进行。
- 不连接或修改生产 RDS，除非用户另行明确授权。
- 不执行 `git reset --hard`、清理工作区或回滚无关改动。
- 不自动提交、推送或部署；这些动作需要用户明确要求。
- 自动化验证、浏览器人工路径和生产真实验证必须分别报告，不得互相替代。

---

### Task 1: 修复企业开户与续费直接阻断

**Files:**
- Modify: `admin/src/views/system/tenant/index.vue`
- Modify: `admin/src/views/fawrs/platform/RenewTenantDialog.vue`
- Modify: `admin/src/views/fawrs/subscription/subscriptionUtils.ts`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/platform/PlatformTenantController.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/subscription/TenantRenewalService.java`
- Modify: `server/ruoyi-modules/ruoyi-system/src/main/java/org/dromara/system/service/impl/SysTenantServiceImpl.java`
- Test: `admin/src/views/fawrs/subscription/subscriptionUtils.test.ts`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/PlatformApiIntegrationTest.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/TenantRenewalIntegrationTest.java`

- [x] 复现并定位续费不更新 `billing_mode` 的根因。
- [x] 续费支持三种计费方式和“期限保持不变”。
- [x] 复现并定位新增企业隐藏 `tenantId` 必填校验。
- [x] 支持指定或自动生成企业编号，实时预览完整管理员账号。
- [x] 修正输入企业编号后套餐选择器被错误禁用的问题。
- [x] 后端验证保留、重复、非法编号以及完整账号全局唯一规则。

### Task 2: 审计开户、续费、收费页面的表单契约

**Files:**
- Audit: `admin/src/views/system/tenant/index.vue`
- Audit: `admin/src/views/fawrs/platform/RenewTenantDialog.vue`
- Audit: `admin/src/views/fawrs/platform/ServicePlanEditor.vue`
- Audit: `admin/src/views/fawrs/platform/servicePlan.vue`
- Audit: `admin/src/views/fawrs/platform/package.vue`
- Audit: `admin/src/views/fawrs/platform/pricing/`
- Audit: `admin/src/views/fawrs/platform/tenantBilling.vue`

- [ ] 逐项核对 `el-form-item prop`、校验规则、初始值、提交字段和后端 DTO。
- [ ] 核对新增/编辑状态下的字段显隐、禁用条件和默认套餐。
- [ ] 核对金额、件数、期限、上下架和计费模式的边界值。
- [ ] 对确认的问题先补失败测试或可重复复现步骤，再做最小修复。

### Task 3: 扫描菜单、路由和接口断链

**Files:**
- Audit: `admin/src/router/index.ts`
- Audit: `admin/src/layout/components/Navbar.vue`
- Audit: `server/script/sql/fawrs/V*.sql`
- Audit: `admin/src/api/fawrs/`
- Audit: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/`

- [ ] 校验动态菜单 `component` 对应的 Vue 文件是否存在。
- [ ] 校验顶部“新增企业”等硬编码入口是否指向真实路由。
- [ ] 对近期 V45-V49 页面逐一检查 API 方法、HTTP 方法和后端映射。
- [ ] 将发现的问题按“阻断 / 数据错误 / 体验”分级，修复阻断和数据错误项。

### Task 4: 真实浏览器冒烟

**Files:**
- Audit target: 本地 `fawrs_test` 后端和 Admin 开发服务器。
- Artifacts: `output/playwright/`

- [ ] 使用平台管理员登录，打开企业列表和新增企业对话框。
- [ ] 验证企业编号、管理员前缀、套餐、密码均可见且可填写；不提交垃圾企业。
- [ ] 打开续费对话框，验证三种模式和三种期限组合可切换。
- [ ] 打开收费项目、充值档位、服务价格和用量页面，确认无动态模块加载失败。
- [ ] 进入一个测试企业，验证首页、商品、批次、售后、通知等核心菜单可打开。
- [ ] 记录控制台错误、失败请求和截图；无法自动验证的项目明确列出。

### Task 5: 全量验证与 V49 发布包

**Files:**
- Modify: `deploy/V49-DEPLOY.md`
- Output: `deploy/out/fawrs-v49-tenant-opening-fix-20261231.tar.gz`

- [ ] 运行 Admin 全部 Vitest、修改文件 ESLint 和生产构建。
- [ ] 运行开户与续费后端集成测试。
- [ ] 运行 `git diff --check`，检查发布 JAR 和 Admin 产物包含本次修复。
- [ ] 生成 SHA256 和简化部署命令。
- [ ] 明确尚未进行的生产真实支付、企微和浏览器全量验收。

---

## 2026-12-31 追加：设置与通知信息架构审计

### 已确认的具体缺陷

1. **通知重发分派错误（数据/功能错误）**：`NotifyService.resend` 对所有非公众号通道都进入短信分支；`WECOM`、`IN_APP`、`MP_SUBSCRIBE`、`WECOM_BOT` 失败记录无法按原通道正确重发。修复时需按 `notify_log.channel` 分派，并为机器人、小程序订阅保留各自上下文。
2. **风控负责人列表越界显示并可能覆盖订阅场景**：`RiskRecipientService.list` 查询全部 `notify_receiver`，没有过滤 `risk_alert`；在风控页编辑一个仅订阅余额提醒的接收人时，保存逻辑会把 `scenes` 改成仅 `risk_alert`，导致原计费通知丢失。
3. **页面展示了尚未接入的事件**：通知场景选项包含 `after_sale`、`commission`、`warehouse`，但后端当前实际接入的新统一通知场景只有 `low_balance`、`arrears`、`recharge_success`、`risk_alert` 和 `manual`。未接入事件应隐藏或明确标注“未启用/规划中”，不能让运营误以为勾选后会收到通知。
4. **渠道配置入口与归属不清**：站内信无需凭证；企微应用在企业“企微凭证”页；群机器人在通知中心；小程序模板在通知中心且还需员工在小程序内订阅；公众号与短信由平台环境变量和平台键值配置；OCR、支付、OSS、第三方小程序又分布在其他页面。当前没有统一的“可用/未配置/由平台运维配置/去处理”状态与跳转。
5. **平台配置文案误导**：公众号凭证异常提示“请先在平台配置中心维护”，但该页只能查看 provider/实现类并编辑 `fawrs_platform_config` 键值，不能维护 `mpAppId`、`mpAppSecret`、短信 AccessKey 等环境变量。需改为真实配置位置和所需环境变量名，或把凭证管理做到后台并加密保存。
6. **平台参数页直接暴露原始键**：`notify.*`、`billing.*`、`qrcode.claim.*` 全部混在同一张表，缺少中文分组、适用范围、默认值、校验和是否需要重启的说明。
7. **同一能力多个入口但缺少主从关系**：通知中心维护接收人，风控中心又维护“通知负责人”；企微凭证同时承担基础应用、客户联系、支付证书和转账配置；“充值档位/服务价格/用量与充值”是三个平级菜单，缺少业务关系说明和互相跳转。

### 待确认的信息架构方案

- **方案 A（低风险整理）**：保留现有页面，只在通知中心增加“渠道配置指引”和跨页面跳转，隐藏未接入事件。
- **方案 B（推荐，任务型通知中心）**：通知中心按“事件订阅、接收人、通道与模板、投递记录、我的消息”组织；每个事件显示真实可用状态；风控页只保留阈值和预警处理，接收人统一跳到通知中心并自动筛选 `risk_alert`；渠道卡片明确企业配置/平台运维及测试入口。
- **方案 C（全量设置中心）**：统一企业设置与平台设置的左侧导航、搜索、权限、配置校验和连通性测试；覆盖通知、企微支付、计费、商城、ERP、存储。范围最大，不适合在上线前一次性重做。

用户最终选择 **A 方案（低风险整理）**，不重做信息架构、不迁移通知表。

### A 方案实施记录（2026-12-31）

- 通知中心顶部增加六类渠道配置指引，标明企业配置/平台运维、具体菜单、环境变量和模板参数位置；有权限时可直接跳转。
- 接收人支持按真实事件筛选；风险页明确仅维护 `risk_alert`，并可跳回通知中心查看全部订阅。
- 事件选项只保留已接入的 `low_balance`、`arrears`、`recharge_success`、`risk_alert`；`after_sale`、`commission`、`warehouse` 不再作为可配置事件，历史日志文案仍可识别。
- 平台配置中心按通知模板、计费默认值、领奖安全和其他参数分组，显示中文配置名及原始键；明确环境变量凭证不在这里维护。
- 修复 `WECHAT_MP` 被误判为短信的问题；失败重发按原通道分派，覆盖企微应用、企微群机器人、小程序订阅、站内、公众号和短信，并保留原企微 userid/机器人/主体等触达对象。
- 修复风控负责人列表未按 `risk_alert` 过滤、保存时把其他场景覆盖成仅 `risk_alert` 的问题；风险实际投递也跳过未订阅该场景的接收人。
- 风控固定接收人仅允许企业内部系统账号或外部联系人，不再把门店、商家、店员作为可全局指定的通知对象；历史业务主体绑定需解绑后保存，事件相关门店与上报店员仍在预警详情中保留。
- 内部账号下拉按主体类型分组；选择后自动带出姓名和联系方式，显示名仍可修改。风控页使用独立的 `/fawrs/risk/principals` 接口，只要求 `fawrs:risk:recipient`，不再依赖通知记录查看权限。
- 本轮未新增商家/店员自动通知；如后续需要，应按每条预警事件的 `storeId` / `staffId` 动态路由到涉事门店或上报店员，而不是维护固定的商家人员名单。
- 公众号缺凭证提示改为真实环境变量名；`.env.example` 补充公众号和阿里云短信变量。
- 本次无数据库结构变更，不需要新增 SQL。
- 验证：后端 `fawrs-business` 336 项测试全部通过；Admin 18 个测试文件、82 项测试全部通过；修改文件 ESLint 与 `pnpm build:prod` 通过。尚未进行真实浏览器、企微和短信通道验收。
