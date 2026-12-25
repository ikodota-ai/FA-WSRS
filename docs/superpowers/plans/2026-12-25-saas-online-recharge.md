# SaaS Online Recharge Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将 SaaS 件数充值从 Mock 演示页补成可配置、可扫码、可验签、可轮询到账的生产链路。

**Architecture:** 复用现有 `RechargeService`、`PayService` 和计费事务；后端生成二维码 Data URL，前端按通道配置显示真实或 Mock 操作；微信回调在现有 AES-GCM 解密前后补充身份与时间校验。

**Tech Stack:** Java 17、Spring Boot 3、ZXing、JUnit 5、Vue 3、TypeScript、Element Plus、Vite。

## Global Constraints

- 不新增数据库表，不修改正式租户、商品、溯源码或支付数据。
- 不提交真实商户密钥、私钥、APIv3 密钥或生产 `.env`。
- 测试类添加 `@Tag("dev")`，定向测试使用 `-DskipTests=false`。
- 不执行 Git commit 或 push，除非用户另行明确要求。

---

### Task 1: 支付二维码生成

**Files:**
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/billing/service/PayQrCodeRenderer.java`
- Test: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/billing/PayQrCodeRendererTest.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/billing/controller/BillingController.java`

**Interfaces:**
- Produces: `PayQrCodeRenderer.toPngDataUrl(String content)`，返回 `data:image/png;base64,...`。
- Consumes: 微信 Native 下单返回的 `codeUrl`。

- [x] 编写 Data URL 和图片尺寸测试并观察失败。
- [x] 使用 `QRCodeWriter`、`MatrixToImageWriter` 实现。
- [x] 在创建充值订单响应中写入 `qrDataUrl`。
- [x] 运行定向测试。

### Task 2: 回调身份与验签配置

**Files:**
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/integration/IntegrationProperties.java`
- Modify: `server/ruoyi-admin/src/main/resources/application.yml`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/integration/pay/WechatPayService.java`
- Test: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/integration/pay/WechatPayServiceNotifyTest.java`

**Interfaces:**
- Produces: `platformPublicKey`、`platformPublicKeyId` 配置。
- Consumes: `Wechatpay-Serial`、`Wechatpay-Timestamp`、解密报文的 `appid` 与 `mchid`。

- [x] 编写有效公钥回调、错误 AppID、错误商户号和过期时间戳测试并观察失败。
- [x] 实现时间窗、密钥选择和身份字段校验。
- [x] 运行定向测试。

### Task 3: 两个充值页面按真实通道展示

**Files:**
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/billing/controller/BillingController.java`
- Modify: `admin/src/views/fawrs/billing/index.vue`
- Modify: `admin/src/views/fawrs/recharge/index.vue`

**Interfaces:**
- Produces: 总览字段 `payProvider`、`mockPayEnabled`；订单字段 `qrDataUrl`。
- Consumes: 现有 `createRechargeOrder`、`getPayOrder`、`mockPayNotify` API。

- [x] 总览返回支付通道和 Mock 开关。
- [x] 管理端计费页展示二维码并条件显示 Mock 按钮。
- [x] 续费 H5 同步展示和条件控制，增加手动刷新支付状态。
- [x] 执行 Admin 生产构建。

### Task 4: 配置文档与整体验证

**Files:**
- Modify: `deploy/.env.example`
- Modify: `docs/CREDENTIALS.md`
- Modify: `docs/WECHAT-PRODUCTION-SETUP.md`

- [x] 补充新版微信支付公钥配置和旧平台证书兼容说明。
- [x] 运行相关后端测试和 Admin 构建。
- [x] 检查最终差异，给出真实凭证配置和小额验收步骤。
