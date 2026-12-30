# V43 统一通知中心 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 统一站内、企微应用/群机器人、公众号、短信和小程序订阅消息，并让管理员、库管、店员等主体共享收件箱与已读状态。

**Architecture:** 扩展 `notify_log` 作为投递记录和站内消息；将风险接收人表升级为 `notify_receiver`；新增小程序绑定/配额、租户模板和群机器人表。业务层通过统一发送服务逐通道隔离投递，Admin SSE 只负责提醒刷新。

**Tech Stack:** Java 17 / Spring Boot / MyBatis-Plus / Sa-Token / MySQL 5.7 / Vue 3 / Element Plus / uni-app。

## Global Constraints

- 不操作生产 RDS，不部署生产，不修改 `.env`。
- 新表和查询必须带 `tenant_id`；异步上下文显式使用 `TenantHelper.ignore`。
- 只允许站内相对链接；Webhook 和 `openid` 不得明文回显。
- 迁移必须兼容 MySQL 5.7，`ALTER TABLE` 列注释使用 `comment '...'`，不得写 `comment = '...'`。
- 测试先观察 RED，再写最小实现；不要声称未执行的真实微信/企微/短信发送已验证。

---

### Task 1: V43 数据结构与主体模型

**Files:** `V43__unified_notification.sql`、`deploy/notify-v43-preflight.sql`、`NotifyLog.java`、`NotifyReceiver.java`、`NotifyWxBinding.java`、`NotifySubscribeQuota.java`、`NotifyMpTemplate.java`、`NotifyBot.java`、`NotifyPrincipal.java`、相关 Mapper。

**Interfaces:** `NotifyPrincipal(String tenantId, String type, Long id, String name)`；类型常量 `SYS_USER/SALESPERSON/STORE/MERCHANT`。

- [x] 编写预检：检查 `notify_log` 新列、`notify_receiver`、四张新表和菜单是否已存在。
- [x] 编写迁移：保留历史风险接收人并回填 `scenes='risk_alert'`，增加菜单 `901101/901102` 与默认角色权限。
- [x] 先用 `NotifyPrincipalTest` 验证主体类型、非法 ID 和站内链接校验失败。
- [x] 实现主体值对象、实体和 Mapper，编译通过。

### Task 2: 站内收件箱与已读

**Files:** `NotifyInboxService.java`、`NotifyInboxController.java`、`StoreNotifyController.java`、`NotifyLogMapper`、测试。

**Interfaces:** `pagePrincipal`、`unreadCount`、`markRead`、`readAll`、`createInApp`。

- [x] 先写跨租户/跨主体不可读、未读数、幂等已读和全部已读测试并确认 RED。
- [x] 实现仅查询当前主体 `IN_APP` 成功日志的收件箱。
- [x] Admin 使用当前 `SYS_USER`；小程序从 `StoreLoginUser` 映射主体。
- [x] 写入站内消息后向 `SYS_USER` 发布 SSE 刷新事件。
- [x] 运行定向测试。

### Task 3: 接收人目录与统一发送

**Files:** `NotifyReceiverService.java`、`NotifyDirectoryService.java`、`NotifyDeliveryService.java`、`NotifyCenterController.java`、`NotifyService.java`、`RiskRecipientService.java`、测试。

**Interfaces:** `options(keyword,type)`、`saveReceiver`、`sendManual`、`sendToReceiver`、`sendBots`。

- [x] 先写主体选项、接收人校验、手动发送逐通道隔离和站内链接测试。
- [x] 复用并升级风险接收人服务，保持原 API 字段兼容。
- [x] 从 `sys_user/salesperson/store/merchant` 加载名称、手机号和企微映射，不信任前端提交的主体目标。
- [x] 实现手动发送、统一批次和日志；公众号/短信复用 `NotifyService.sendDirect`。
- [x] 风控 `IN_APP` 写入关联主体，保留风险送达记录和一次性链接。
- [x] 财务场景存在新接收人时按 `scenes` 发送，否则保留旧回退。

### Task 4: 群机器人与小程序订阅

**Files:** `NotifyBotService.java`、`WecomBotClient.java`、`NotifyWxIdentityClient.java`、`MpSubscribeService.java`、模板/配额服务、控制器、测试。

**Interfaces:** `sendBot`、`bindAndAccept`、`sendSubscribe(receiver,scene,params)`。

- [x] 先用伪造 HTTP 边界测试 Webhook payload、密钥不回显、配额为 0 不发送、成功扣减和失败不扣减。
- [x] 实现机器人增删改、测试发送和按场景发送；Webhook 加密保存。
- [x] 复用第三方平台 `authorizerAccessToken` 与 `jscode2session`，按主体保存加密 openid。
- [x] 实现租户模板配置、授权配额上报、订阅发送和错误留痕。

### Task 5: Admin 通知中心与顶部未读

**Files:** `admin/src/api/fawrs/notify.ts`、`admin/src/views/fawrs/notify/index.vue`、`admin/src/layout/components/notice/index.vue`、`admin/src/store/modules/notice.ts`、必要组件与工具测试。

- [x] 先写通知筛选、主体标签、链接校验和未读状态工具测试。
- [x] 改造顶部弹层为真实消息、未读数、单条/全部已读。
- [x] 页面增加我的消息、发送记录、接收人、机器人、小程序模板和手动发送。
- [x] 风险负责人编辑增加“从账号选择”，保留手工外部联系人。
- [x] 运行 Vitest 与 Admin 生产构建。

### Task 6: 小程序消息中心与订阅授权

**Files:** `app/src/api/notify.ts`、`app/src/pages/notify/index.vue`、`app/src/pages.json`、首页/我的入口、`app/src/api/types.ts`。

- [x] 先写主体展示、订阅结果计数和站内链接工具测试（若已有测试设施）。
- [x] 实现消息列表、未读、单条/全部已读、下拉刷新和相对路径跳转。
- [x] 微信小程序内请求订阅授权并上报；H5 不显示授权按钮。
- [x] 运行 type-check、H5 和微信小程序构建。

### Task 7: 全量验证、OEM 与部署文档

**Files:** `deploy/V43-DEPLOY.md`、`deploy/notify-v43-preflight.sql`、`fawrs-oem-seed.sql`、验证记录。

- [x] 运行 `fawrs-business` 全量测试和 Admin 测试，修复本期回归。
- [x] 在 MySQL 5.7 临时库从 V1 迁移至 V43，并导入 OEM 空库验证。
- [x] 构建后端、Admin、H5、微信小程序。
- [x] 写部署顺序、权限配置、模板字段和未覆盖的真实通道联调。

## 验证记录（2026-12-30）

- `fawrs-business`：`Tests run: 296, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`。
- Admin：`notifyUtils.test.ts` 3/3 通过；`npm run build:prod` 成功。
- 小程序：`npm run type-check`、`npm run build:h5`、`npm run build:mp-weixin` 均成功；H5 资源前缀为 `/h5/`。
- 后端打包：`mvn -pl ruoyi-admin -am -DskipTests package` 成功，生成 `ruoyi-admin/target/ruoyi-admin.jar`。
- 数据库：本机 MySQL 5.7 从 V1 全量迁移至 V43 成功；重新生成 OEM 种子并在空库导入成功，5 张通知相关表及 `901101/901102` 权限存在。
- 安全回归：旧 `tenant_notify` 读取脱敏；掩码提交保留原 openid；大小写公众号通道发送记录均脱敏；Webhook 不明文回显。
- 未执行真实企微、公众号、短信和微信订阅消息发送，外部通道仍需上线后用真实凭证联调。
