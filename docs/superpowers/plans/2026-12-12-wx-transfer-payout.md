# 新版微信商家转账 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在保留 Mock 和旧企微红包的前提下，支持 2025-01-15 新版“商家转账”的逐笔确认与免确认授权，并保证回调、查单、预算和码锁一致。

**Architecture:** 新增独立 `WxTransferGateway` 和 APIv3 签名/验签客户端，与旧 `WeworkRedpackGateway` 并列。支付单固化通道、商户号、AppID 和模式；所有状态通过 `QrcodeClaimOrderService` 的条件更新推进，网络不确定时只查原商户单号。

**Tech Stack:** Java 17、Spring Boot 3、MyBatis-Plus、MySQL 5.7、Redis、微信支付 APIv3、RSA SHA-256、AES-GCM、JUnit 5、MockMvc、Vue 3 + Element Plus。

## Global Constraints

- 必须使用新版 `/v3/fund-app/mch-transfer/**`，不得接入旧“企业付款到零钱”接口。
- 不允许在 `SYSTEM_ERROR`、超时、`UNKNOWN`、权限错误或网络异常时自动换通道、换模式或更换商户单号重发。
- 只有 `SUCCESS` 能把码置为已领奖；`FAIL/CANCELLED` 才释放码锁、奖项和预算；`ACCEPTED/PROCESSING/WAIT_USER_CONFIRM/TRANSFERING/CANCELING` 保持处理中。
- 平台最低金额默认 100 分且可配；租户单笔上限默认 20000 分。本轮不收集收款人姓名，不配置 `>=200000` 分的奖项。
- 支付私钥、APIv3 密钥、openid 不得明文落日志或回显 Admin。
- 依赖第一阶段 V33 的 `customer_id`、顾客身份和 `QrcodeClaimConfigService`；先完成 `2026-12-12-qrcode-single-code-claim-identity.md`。
- 不自动提交或推送 Git；只有用户当次明确要求时才执行。
- 测试命令、JDK 17 和 MySQL 测试库沿用第一阶段 Global Constraints。
- 设计依据：`docs/superpowers/specs/2026-12-12-qrcode-single-code-claim-and-wx-transfer-design.md` §10～§16。

---

### Task 1: V34 配置、支付单和授权表

**Files:**
- Create: `server/script/sql/fawrs/V34__qrcode_wx_transfer.sql`
- Create: `deploy/qrcode-v34-preflight.sql`
- Modify: `.../qrcode/domain/TenantWeworkConfig.java`
- Modify: `.../qrcode/domain/QrcodePaymentOrder.java`
- Create: `.../qrcode/domain/QrcodeTransferAuth.java`
- Create: `.../qrcode/domain/QrcodePaymentEvent.java`
- Create: `.../qrcode/mapper/QrcodeTransferAuthMapper.java`
- Create: `.../qrcode/mapper/QrcodePaymentEventMapper.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeWxTransferSchemaTest.java`

**Interfaces:**
- Produces: `PROVIDER_WX_TRANSFER="wx_transfer"`、`TRANSFER_MODE_CONFIRM="confirm"`、`TRANSFER_MODE_AUTO="auto"`。
- Produces: 支付单 `mchId/appid/transferMode/channelStatus/packageInfo/customerId/authorizationId`。

- [x] **Step 1: 写结构测试并确认失败**

```java
@Test
void v34TransferTablesAndColumnsExist() {
    assertEquals(2, jdbcTemplate.queryForObject(
        "select count(*) from information_schema.tables where table_schema=database() "
            + "and table_name in ('qrcode_transfer_auth','qrcode_payment_event')", Integer.class));
    assertTrue(columnCount("tenant_wework_config", "transfer_mode", "transfer_appid",
        "transfer_scene_id", "transfer_scene_report", "merchant_private_key_enc",
        "merchant_cert_serial", "wechatpay_public_key_id", "wechatpay_public_key_enc",
        "transfer_single_max_fen") >= 9);
    assertTrue(columnCount("qrcode_payment_order", "mch_id", "appid", "transfer_mode",
        "channel_status", "package_info", "customer_id", "authorization_id") >= 7);
}
```

Expected: FAIL，V34 尚不存在。

- [x] **Step 2: 编写迁移**

```sql
alter table tenant_wework_config
    modify column provider varchar(20) not null default 'mock',
    add column transfer_mode varchar(20) null,
    add column transfer_appid varchar(64) null,
    add column transfer_scene_id varchar(64) null,
    add column transfer_scene_report text null,
    add column merchant_private_key_enc text null,
    add column merchant_cert_serial varchar(128) null,
    add column wechatpay_public_key_id varchar(128) null,
    add column wechatpay_public_key_enc text null,
    add column transfer_single_max_fen int not null default 20000;

alter table qrcode_payment_order
    add column mch_id varchar(32) null,
    add column appid varchar(64) null,
    add column transfer_mode varchar(20) null,
    add column channel_status varchar(40) null,
    add column package_info varchar(1024) null,
    add column customer_id bigint null,
    add column authorization_id varchar(128) null,
    add key idx_qpo_channel_query (tenant_id, channel_status, next_query_time);

create table qrcode_transfer_auth (
    id bigint auto_increment primary key,
    tenant_id varchar(20) not null,
    customer_id bigint null,
    external_userid_hash char(64) not null,
    mch_id varchar(32) not null,
    appid varchar(64) not null,
    scene_id varchar(64) null,
    out_authorization_no varchar(64) not null,
    authorization_id varchar(128) null,
    channel_status varchar(40) not null,
    request_time datetime null,
    success_time datetime null,
    expire_time datetime null,
    create_time datetime null,
    update_time datetime null,
    unique key uk_qwta_out_no (out_authorization_no),
    key idx_qwta_lookup (tenant_id, mch_id, appid, external_userid_hash, scene_id, channel_status)
) engine=innodb default charset=utf8mb4 comment='新版商家转账免确认授权';

create table qrcode_payment_event (
    id bigint auto_increment primary key,
    tenant_id varchar(20) not null,
    event_id varchar(128) not null,
    event_type varchar(64) null,
    mch_bill_no varchar(64) null,
    channel_status varchar(40) null,
    process_status varchar(20) not null default 'RECEIVED',
    create_time datetime null,
    update_time datetime null,
    unique key uk_qwpe_tenant_event (tenant_id, event_id),
    key idx_qwpe_bill (mch_bill_no)
) engine=innodb default charset=utf8mb4 comment='微信支付回调事件幂等记录';
```

预检逐项列出这些表、列、索引和 `provider` 当前长度；生产已有任一项时由实施人员从本次 ALTER 中移除对应语句，禁止重复执行。

- [x] **Step 3: 应用测试库并补实体**

```bash
mysql -h127.0.0.1 -uroot -p133301 fawrs_test < server/script/sql/fawrs/V34__qrcode_wx_transfer.sql
```

实体使用 `@TableName` 和 `@TableId(AUTO)`；金额、状态和时间字段类型与现有支付单一致。两个测试 clean SQL 增加 `qrcode_payment_event`、`qrcode_transfer_auth` 删除语句，并确保它们在支付单和顾客之前删除。

- [x] **Step 4: 重跑结构测试**

Run `-Dtest=QrcodeWxTransferSchemaTest,QrcodePaymentSchemaIntegrationTest`。Expected PASS。

---

### Task 2: APIv3 签名、HTTP 与回调解密基础组件

**Files:**
- Create: `.../qrcode/wxpay/WxPayV3Credentials.java`
- Create: `.../qrcode/wxpay/WxPayV3Signer.java`
- Create: `.../qrcode/wxpay/WxPayV3Client.java`
- Create: `.../qrcode/wxpay/WxPayV3Crypto.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/qrcode/wxpay/WxPayV3SignerTest.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/qrcode/wxpay/WxPayV3CryptoTest.java`

**Interfaces:**

```java
String sign(String method, String canonicalPath, String timestamp,
            String nonce, String body, String privateKeyPem);
JSONObject post(WxPayV3Credentials credentials, String path, Object body);
JSONObject get(WxPayV3Credentials credentials, String path);
String decryptResource(String apiV3Key, String associatedData,
                       String nonce, String ciphertext);
```

- [x] **Step 1: 写签名串和 AES-GCM 测试**

签名测试生成临时 RSA 2048 密钥，使用 `Signature.getInstance("SHA256withRSA")` 对以下规范串验签：

```text
POST
/v3/fund-app/mch-transfer/transfer-bills
1760000000
test-nonce
{"appid":"wx-test"}
```

AES 测试使用 32 字节测试密钥、12 字节 nonce、固定 associatedData 和明文，加密后调用 `decryptResource` 断言得到原 JSON；错误认证标签必须抛出异常。

Expected: FAIL，组件不存在。

- [x] **Step 2: 实现签名和 HTTP 客户端**

`WxPayV3Signer` 按 `HTTP方法\nURL（含查询串、不含域名）\n时间戳\n随机串\n请求体\n` 生成签名；Authorization 使用：

```text
WECHATPAY2-SHA256-RSA2048 mchid="...",nonce_str="...",signature="...",timestamp="...",serial_no="..."
```

`WxPayV3Client` 使用 JDK `HttpClient`，连接超时 5 秒、读取超时 20 秒；非 2xx 时保留 HTTP 状态、微信 `code/message` 和请求路径，不把 Authorization、私钥或完整响应密文写入异常。响应验签使用租户微信支付公钥；时间戳偏差超过 5 分钟拒绝。网络异常向上抛出，由支付服务归类为 `UNKNOWN`。

- [x] **Step 3: 实现回调 AES-GCM**

`WxPayV3Crypto` 使用 `AES/GCM/NoPadding`，GCM tag 长度 128 bit；`ciphertext` 先 Base64 解码，associatedData/nonce 按 UTF-8 使用。解密失败返回可诊断异常，不捕获后当作成功事件。

- [x] **Step 4: 运行测试**

Run `-Dtest=WxPayV3SignerTest,WxPayV3CryptoTest`。Expected PASS。

---

### Task 3: 租户配置、通道路由和支付单快照

**Files:**
- Modify: `.../qrcode/dto/WeworkConfigBody.java`
- Modify: `.../qrcode/service/TenantWeworkConfigService.java`
- Modify: `.../qrcode/service/QrcodeClaimOrderService.java`
- Modify: `.../qrcode/gateway/RedpackCommand.java`
- Modify: `.../qrcode/gateway/RedpackResult.java`
- Modify: `.../qrcode/gateway/RedpackStatus.java`
- Modify: `.../qrcode/gateway/RedpackService.java`
- Test: `QrcodePaymentSchemaIntegrationTest.java`
- Test: `QrcodeClaimOrderIntegrationTest.java`

**Interfaces:**

```java
record RedpackCommand(..., String channel, String transferMode,
                      String appid, String outAuthorizationNo) {
    // 保留原六参数构造器，旧网关和旧测试无需改动。
}
record RedpackResult(RedpackStatus status, String channelOrderNo,
                     String failCode, String failReason,
                     String channelStatus, String packageInfo,
                     String authorizationId) {
    // 保留原四参数构造器。
}
```

`RedpackStatus` 新增 `PENDING`，表示微信已受理但未终态；它与表示结果不确定的 `UNKNOWN` 分开。

- [x] **Step 1: 写配置校验和通道固化测试**

测试 `provider=wx_transfer, transfer_mode=confirm` 缺少 `appid/apiV3Key/privateKey/certSerial/publicKeyId/publicKey` 时保存失败；全部存在时保存成功且 VO 只有 `hasMerchantPrivateKey/hasWechatpayPublicKey=true`，不返回私钥明文。

创建订单后断言：

```java
assertEquals("wx_transfer", order.getChannel());
assertEquals("confirm", order.getTransferMode());
assertEquals("wx-transfer-app", order.getAppid());
assertEquals("1900000000", order.getMchId());
```

Expected: FAIL，字段和校验不存在。

- [x] **Step 2: 扩展配置保存和读取**

`provider` 允许 `mock/wework/wx_transfer`；`wx_transfer` 时 `transferMode` 只允许 `confirm/auto`，`transferAppid/mchId/transferSceneId` 必填，APIv3 密钥、私钥、证书序列号、公钥 ID 和公钥必须已存在。场景报备 JSON 可为空，但非空时必须是合法 JSON。私钥和公钥内容沿用 `encrypt(...)`；留空保持原值。

`WeworkConfigBody` 在 record 末尾追加上述字段，并保留现有 16 参数构造器委托到新的全参数构造器，避免旧测试和旧调用点编译失败。

`missingRedpackFields` 对 `wx_transfer` 返回新版字段缺失列表；`redpackReady` 在该模式表示转账配置就绪。存在非终态支付单时禁止修改 `provider/mchId/transferMode`，由配置服务查询 `qrcode_payment_order` 后给出明确错误。

- [x] **Step 3: 创建订单时固化通道**

根据当前租户配置设置 `channel`：`wework -> wework_redpack`、`wx_transfer -> wx_transfer`、其他 -> `mock`；同时保存 `mchId/appid/transferMode/customerId`。`RedpackService.gatewayFor(command)` 优先按 `command.channel()` 选择支付单所属网关，不再在查单时重新读取当前 provider 决定通道。

创建 `wx_transfer` 订单前额外校验 `amountFen <= transferSingleMaxFen`；金额大于等于 200000 分直接拒绝，提示本轮未启用收款人姓名校验。活动保存和启用时也通过当前租户配置校验每个固定奖/随机奖可能金额不超过该上限，未配置时使用 20000 分。

修改 `QrcodePaymentService.ensureOpenid` 的通道判断：`wework` 和 `wx_transfer` 都允许调用 `convert_to_openid` 并复用加密缓存；只有显式 `mock` 不请求企微。

- [x] **Step 4: 运行测试**

Run `-Dtest=QrcodePaymentSchemaIntegrationTest,QrcodeClaimOrderIntegrationTest,QrcodeRedpackIntegrationTest`。Expected PASS。

---

### Task 4: 逐笔确认转账与处理中状态

**Files:**
- Create: `.../qrcode/gateway/WxTransferGateway.java`
- Modify: `.../qrcode/service/QrcodePaymentService.java`
- Modify: `.../qrcode/service/QrcodeClaimOrderService.java`
- Modify: `.../qrcode/service/LandingModel.java`
- Modify: `.../qrcode/controller/QrcodeLandingController.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeWxTransferGatewayTest.java`
- Test: `QrcodePaymentReconciliationIntegrationTest.java`

**Interfaces:**

```java
RedpackResult send(RedpackCommand command);
RedpackResult query(RedpackCommand command);
```

`WxTransferGateway.channel()` 返回 `wx_transfer`；`send` 在 confirm 模式调用 `/v3/fund-app/mch-transfer/transfer-bills`，`query` 始终调用 out-bill-no 查单接口。

- [x] **Step 1: 写渠道状态映射测试**

使用 mock `WxPayV3Client` 或本地 HTTP 桩：

```java
when(client.post(any(), anyString(), any())).thenReturn(json(
    "out_bill_no", "MOCK123", "state", "WAIT_USER_CONFIRM",
    "package_info", "package-value"));
RedpackResult result = gateway.send(command);
assertEquals(RedpackStatus.PENDING, result.status());
assertEquals("WAIT_USER_CONFIRM", result.channelStatus());
assertEquals("package-value", result.packageInfo());
```

另参数化 `ACCEPTED/PROCESSING/TRANSFERING/CANCELING -> PENDING`、`SUCCESS -> SUCCESS`、`FAIL/CANCELLED -> FAILED`；抛 `SocketTimeoutException` 时返回 `UNKNOWN`，且 `mchBillNo` 保持原值。

Expected: FAIL，gateway 不存在。

- [x] **Step 2: 实现请求和状态映射**

普通转账请求包含 `appid、out_bill_no、transfer_scene_id、openid、transfer_amount、transfer_remark`；配置了场景报备时传 `transfer_scene_report_infos`。不得传 `user_name`。查询只使用原 `out_bill_no`。

`QrcodePaymentService.applyResult` 增加 `PENDING -> orderService.markProcessing(...)`。`markProcessing` 仅更新 `channelStatus/packageInfo/authorizationId/nextQueryTime/updateTime`，本地状态保持 `PROCESSING`，不得清空码锁或释放预算。

- [x] **Step 3: H5 拉起确认页**

`LandingModel` 末尾增加 `transferAppId/transferPackageInfo/channelStatus`，保留原构造器并增加 `withTransfer(...)`。支付结果为 `WAIT_USER_CONFIRM` 时标题为“请确认收款”，详情为“确认后微信将转账到您的微信账户”，页面输出经 HTML 转义的 AppID/package，并调用：

```javascript
WeixinJSBridge.invoke('requestMerchantTransfer', {
  mchId: mchId, appId: appId, package: packageInfo
}, function () {
  setTimeout(function () { window.location.reload(); }, 1500);
});
```

前端回调只刷新页面，不调用成功标记。JS-SDK 签名由 `WeworkApiClient` 新增 `jsapiTicket` 缓存方法和 `QrcodePaymentService` 的签名辅助方法提供；若真机不需要 `wx.config`，也不得把 ticket/secret 输出到页面。

- [x] **Step 4: 运行测试**

Run `-Dtest=QrcodeWxTransferGatewayTest,QrcodePaymentReconciliationIntegrationTest,QrcodeClaimOrderIntegrationTest`。Expected PASS。

---

### Task 5: 免确认授权与后续自动转账

**Files:**
- Create: `.../qrcode/service/QrcodeTransferAuthService.java`
- Modify: `.../qrcode/gateway/WxTransferGateway.java`
- Modify: `.../qrcode/service/QrcodePaymentService.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeTransferAuthIntegrationTest.java`

**Interfaces:**

```java
QrcodeTransferAuth beginOrReuse(QrcodePaymentOrder order);
void applyAuthorizationResult(String outAuthorizationNo, RedpackResult result);
Optional<QrcodeTransferAuth> findValid(String tenantId, String mchId,
                                       String appid, String userHash, String sceneId);
```

- [x] **Step 1: 写首次授权和后续复用测试**

首次 auto 订单没有授权记录，断言请求路径为 `pre-transfer-with-authorization`，并创建 `channel_status=WAIT_USER_CONFIRM` 的授权行。模拟授权成功后，第二笔订单断言路径为 `/transfer` 且携带同一个 `out_authorization_no`。授权状态为 `FAILED/CANCELLED` 时不得被 `findValid` 返回，也不得改用 confirm 接口。

Expected: FAIL，授权服务不存在。

- [x] **Step 2: 实现授权记录与接口编排**

`outAuthorizationNo` 使用 `AUTH + yyyyMMdd + 10 位授权表 ID`，长度不超过 64；先插入授权行再回填单号。有效授权条件为 `channel_status='AUTHORIZED'` 且未过期。

无有效授权时，auto 模式调用 `pre-transfer-with-authorization`，同时保存支付单和授权的 `out_authorization_no/authorization_id`；有有效授权时调用授权后 `/transfer`。查询支付单时同步查询关联授权；明确成功后把授权置为 `AUTHORIZED` 并保存 `authorization_id/success_time`，失败/取消只更新授权状态，不影响其他顾客。

- [x] **Step 3: 运行测试**

Run `-Dtest=QrcodeTransferAuthIntegrationTest,QrcodeWxTransferGatewayTest`。Expected PASS。

---

### Task 6: 微信支付回调验签、幂等与查单推进

**Files:**
- Create: `.../qrcode/controller/WxTransferCallbackController.java`
- Create: `.../qrcode/service/WxTransferCallbackService.java`
- Modify: `server/ruoyi-admin/src/main/resources/application.yml`
- Modify: `.../qrcode/service/QrcodePaymentService.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeWxTransferCallbackIntegrationTest.java`

**Interfaces:**

```java
String handle(String tenantId, String timestamp, String nonce,
              String signature, String serial, String body);
```

- [x] **Step 1: 写重复回调和金额不符测试**

使用测试私钥构造签名和 AES-GCM 资源体：

1. 第一次 `TRANSFERING/SUCCESS` 回调通过并触发一次查单/状态推进。
2. 相同 `event_id` 第二次调用不重复推进，返回成功。
3. 错误签名、过期时间戳、错误 APIv3 密钥、`out_bill_no` 不存在、金额不一致均拒绝。
4. 回调与定时查单同时执行时，成功日志仍只有一条。

Expected: FAIL，控制器不存在。

- [x] **Step 2: 实现回调**

路径为 `POST /fawrs/qrcode/wx-transfer/callback/{tenantId}`；从配置加载公钥和 APIv3 密钥，校验微信支付签名与时间戳，解密 resource。核对 `mchid/appid/out_bill_no/transfer_amount` 后插入 `qrcode_payment_event` 作为幂等键；重复事件直接返回成功。

事件处理采用“记录事件 + 按商户单号调用原单查单”的方式，不直接信任回调中的成功状态。查单成功后更新事件 `process_status=PROCESSED`；查单异常时保持 `RECEIVED` 并返回非 2xx，让微信重试。

在 `application.yml` 的安全白名单加入该回调模式；不得放行 `/fawrs/qrcode/record/**` 或配置接口。

- [x] **Step 3: 验证定时查单**

现有 `QrcodePaymentReconciliationJob` 继续扫描 `PROCESSING/UNKNOWN`。确认 `WAIT_USER_CONFIRM` 不会被排除，`next_query_time` 会更新；超过 24 小时的 UNKNOWN 仍不能自动 FAILED。

- [x] **Step 4: 运行测试**

Run `-Dtest=QrcodeWxTransferCallbackIntegrationTest,QrcodePaymentReconciliationIntegrationTest`。Expected PASS。

---

### Task 7: Admin 配置、支付记录与全量验收

**Files:**
- Modify: `admin/src/views/fawrs/wework/config.vue`
- Modify: `admin/src/api/fawrs/weworkConfig.ts`
- Modify: `admin/src/views/fawrs/qrcode/components/PaymentRecordTab.vue`
- Modify: `admin/src/views/fawrs/qrcode/components/ClaimRecordTab.vue`
- Modify: `docs/WECHAT-COM-MAPPING.md`
- Modify: `docs/DEPLOY.md`
- Modify: `docs/DATA-DICTIONARY.md`

- [x] **Step 1: 完成四种收款模式界面**

单选项按 spec §11.1 显示 Mock、旧企微红包、新版逐笔确认、新版免确认。选择 `wx_transfer` 后展示 AppID、场景 ID、场景报备 JSON、商户号、APIv3 密钥、商户私钥、证书序列号、微信支付公钥 ID/公钥和单笔上限。所有 secret 输入框留空表示不变，并显示 `hasXxx` 状态。

支付记录增加 `channelStatus`、AppID、模式和 package 状态；`UNKNOWN` 只显示“同步结果”，不得出现“换单重发”。

- [x] **Step 2: 构建与全量测试**

```bash
cd server
JAVA_HOME="$HOME/dev/tools/jdk-17.0.20.1+1/Contents/Home" \
mvn -pl ruoyi-admin -am -Dtest='Qrcode*,Wework*,WxPayV3*' \
  -Dsurefire.failIfNoSpecifiedTests=false test
cd ../admin && npm run build:prod
```

Expected: 全部 PASS、Admin 构建成功。

- [x] **Step 3: 更新部署与联调清单**

部署文档写明：先 V33 后 V34；回调地址为 `https://正式域名/fawrs/qrcode/wx-transfer/callback/{tenantId}`；微信商户平台配置 APIv3 公钥/证书和可信域名；真实小额验证逐笔确认 1 元、首次授权和第二笔免确认。`WECHAT-COM-MAPPING.md` 记录新版接口、状态映射和“不自动切换通道”原则。

- [x] **Step 4: 真实凭证门禁检查**

没有真实凭证时只允许 Mock/旧通道验收，不得声称新版转账已实测。真实联调必须确认 `convert_to_openid` 与 `transferAppid` 归属、JSAPI 确认收款和回调可达；若不兼容，保持 `wx_transfer` 停用并记录具体微信错误，不修改收款人为其他 AppID。

- [x] **Step 5: 最终差异检查**

Run `git diff --check` 和 `git status --short`。确认未写入真实商户私钥、APIv3 密钥或生产回调密文；未自动提交 Git。

## 验收记录（2026-12-13）

- 后端活码、企微和微信支付定向回归：32 个测试类、167 个测试，0 failures / 0 errors；其中 `ruoyi-admin` 为 155 个测试。
- 新增回调错误 APIv3 密钥、不存在商户单号、回调与定时查单并发测试；并发用例先复现 MySQL 可重复读快照导致的误报，修复为条件更新失败后使用当前读复查并通过。
- Admin `npm run build:prod` 构建成功。
- OEM 种子从空库按 V1～V34 顺序重建并导出成功，包含 `qrcode_transfer_auth`、`qrcode_payment_event` 和 V33 权限。
- 未使用真实微信支付凭证，因此新版商家转账尚未完成真实小额资金、确认收款、授权和公钥 ID 联调。
