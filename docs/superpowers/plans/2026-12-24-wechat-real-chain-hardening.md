# 微信真实链路与生产安全切换 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在暂停商城分销联动的前提下，确保企微、第三方平台、员工小程序和顾客领奖链路只产生真实结果，并让缺失凭证或权限明确失败。

**Architecture:** 平台级第三方平台与租户级企微/支付配置继续分离；匿名回调必须验签、核销 state 或校验幂等单；生产通过 `FAWRS_INTEGRATION_WECHAT_MOCK_ALLOWED=false` 关闭所有可伪造成功的演示入口。

**Tech Stack:** Java 17、Spring Boot 3、MyBatis-Plus、Redis、JUnit 5/Mockito、Vue 3、uni-app。

## Global Constraints

- 不实现员工分销 ID、商城广告跳转、商城关系核验或 UnionID 商城映射。
- 不用 Mock 返回冒充真实微信、企微、支付或发布成功。
- 不发起真实付款、转账或退款；只验证配置、签名、状态机和本地桩。
- 不提交或回显 AppSecret、APIv3 密钥、私钥、证书密码。
- 本轮不 commit/push；保留工作区已有改动。

---

### Task 1: 封堵支付充值与公众号 OAuth 的匿名 Mock 成功入口

**Files:**
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/billing/controller/PayNotifyController.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/notify/service/MpOauthService.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/WechatMockEntryPointPolicyTest.java`

**Interfaces:**
- Consumes: `IntegrationProperties.isWechatMockAllowed()`
- Produces: Mock 关闭时抛出 HTTP 业务码 501，且不写充值单、不写 OpenID、不消耗 OAuth state。

- [x] 为 `/fawrs/pay/mock-notify`、`buildBindUrl`、`mockCallback` 写失败测试。
- [x] 定向运行测试并确认因缺少开关判断而失败。
- [x] 在任何 Redis、数据库或入账副作用之前检查开关。
- [x] 重跑测试确认 GREEN。

### Task 2: 审计真实微信链路剩余缺口

**Files:**
- Inspect: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/wechatopen/`
- Inspect: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/`
- Inspect: `app/src/`
- Modify only for confirmed critical gaps, with a failing regression test first.

**Interfaces:**
- Consumes: 现有第三方平台授权/发布、企微回调/OpenID、领奖票据、商家转账接口。
- Produces: 明确的“已实现并验证 / 需真实凭证验收 / 未实现”边界；发现的关键缺陷有测试和修复。

- [x] 全局搜索剩余 `mock`、`TODO`、未支持入口和伪成功分支。
- [x] 核对匿名回调、限时票据、金额与状态流转、回调幂等和平台/租户配置隔离。
- [x] 对确认的关键缺陷先写复现测试，再做最小修复（本轮未发现需另改的新缺陷）。

### Task 3: 定向回归与构建

**Files:**
- Test sources under `server/ruoyi-admin/src/test/java/org/dromara/fawrs/`
- Build outputs under `server/ruoyi-admin/target/` and `admin/dist/`

- [x] 运行新增策略测试和受影响的 OAuth、第三方平台、企微、领奖、转账回归（22 类、105 个测试，0 失败/0 错误）。
- [x] 完整打包后端；Admin 本轮未改，沿用已验证构建；H5 与微信小程序重新构建成功。
- [x] 检查退出码与 Surefire 报告，记录真实测试数量（105 个，0 失败/0 错误）。
- [x] 更新部署说明和环境变量，不声称真实微信联调已经通过。

### Task 4: 交付部署包与上线验收清单

**Files:**
- Create: `deploy/out/` 下的版本包与 SHA256（如需要）
- Modify: `docs/DEPLOY.md`、`docs/GO-LIVE-CHECKLIST.md`（仅在实际操作变化时）

- [x] 汇总无数据库变更/需执行 SQL 的真实情况（本轮仅 Java/测试/文档变更，无 SQL）。
- [x] 给出生产环境变量、重启和冒烟命令（见部署包 `README.md`）。
- [x] 列出必须由企业真实账号完成的验收项，以及商城联动的暂停边界。
