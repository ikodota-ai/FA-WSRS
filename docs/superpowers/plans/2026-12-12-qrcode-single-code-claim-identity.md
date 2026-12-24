# 单码领奖与顾客身份审计 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让顾客可重复进入、按单码查看和领取奖品，支持老客识别、多码领取、退货状态及后台完整身份审计。

**Architecture:** 在现有服务端 H5 与 MyBatis-Plus 活码域内增加“企业顾客—码关系—支付单”查询模型；保留原二维码 URL、码状态和支付单资金锁。V33 先做向后兼容扩列，随后由统一状态解析器约束 H5、后台和退货行为。

**Tech Stack:** Java 17、Spring Boot 3、MyBatis-Plus、MySQL 5.7、Redis、Sa-Token、JUnit 5、MockMvc、Vue 3 + Element Plus。

## Global Constraints

- 数据库为 MySQL 5.7；不得使用 `ADD COLUMN IF NOT EXISTS`、窗口函数或 MySQL 8 专属语法。
- 溯源码 `unique_value` 保持全局唯一；一码最多成功领取一次。
- 不新增顾客小程序、顾客订单或购物车；顾客端继续使用 `/fawrs/qrcode/**` 服务端 H5。
- 所有密钥、openid 继续加密；列表和导出默认脱敏，完整 external_userid 只能通过 `fawrs:qrcode:identity` 独立接口查看。
- 支付结果未知、处理中、待确认时不得释放码锁；本计划不实现新版微信转账，只保证现有 Mock/旧企微红包链路不被破坏。
- 不自动提交或推送 Git；只有用户当次明确要求时才执行 `git commit` / `git push`。
- 本地 JDK 17 使用 `$HOME/dev/tools/jdk-17.0.20.1+1/Contents/Home`；测试库为 `127.0.0.1:3306/fawrs_test`，账号 `root/133301`。
- 测试命令在 `server/` 下执行；`-Dsurefire.failIfNoSpecifiedTests=false` 防止 `-am` 在上游模块找不到指定测试时失败。
- 设计依据：`docs/superpowers/specs/2026-12-12-qrcode-single-code-claim-and-wx-transfer-design.md` §5～§10、§12.1、§13～§15。

---

### Task 1: V33 顾客、上报与退货数据结构

**Files:**
- Create: `server/script/sql/fawrs/V33__qrcode_customer_return_identity.sql`
- Create: `deploy/qrcode-v33-preflight.sql`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeWeworkCustomer.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/mapper/QrcodeWeworkCustomerMapper.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeWeworkBind.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeUniqueCode.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeClaimLog.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeScanLog.java`
- Modify: `server/ruoyi-admin/src/test/resources/sql/fawrs-qrcode-clean.sql`
- Modify: `server/ruoyi-admin/src/test/resources/sql/fawrs-qrreport-clean.sql`
- Create: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeCustomerIdentitySchemaTest.java`

**Interfaces:**
- Produces: `QrcodeWeworkCustomer` 对应表 `qrcode_wework_customer`；后续任务使用 `customerId、externalUserid、externalUseridHash、openidEnc`。
- Produces: `QrcodeUniqueCode.reportOperatorType/reportOperatorId/reportOperatorName/returnFlag/returnTime/returnOrderNo`。
- Produces: `QrcodeClaimLog.bindId/customerId/externalUseridHash` 和 `QrcodeScanLog.customerId`。

- [ ] **Step 1: 写结构测试并确认失败**

```java
@SpringBootTest
@ActiveProfiles("test")
@Tag("dev")
class QrcodeCustomerIdentitySchemaTest {
    @Autowired JdbcTemplate jdbcTemplate;

    @Test
    void v33CustomerReturnAndAuditColumnsExist() {
        assertEquals(1, jdbcTemplate.queryForObject(
            "select count(*) from information_schema.tables where table_schema=database() "
                + "and table_name='qrcode_wework_customer'", Integer.class));
        assertEquals(8, columnCount("qrcode_unique_code",
            "report_merchant_id", "report_store_id", "report_operator_type",
            "report_operator_id", "report_operator_name", "return_flag",
            "return_time", "return_order_no"));
        assertEquals(3, columnCount("qrcode_claim_log",
            "bind_id", "customer_id", "external_userid_hash"));
    }

    private Integer columnCount(String table, String... columns) {
        String placeholders = String.join(",", java.util.Collections.nCopies(columns.length, "?"));
        return jdbcTemplate.queryForObject(
            "select count(*) from information_schema.columns where table_schema=database() "
                + "and table_name=? and column_name in (" + placeholders + ")",
            Integer.class, concatArgs(table, columns));
    }

    private Object[] concatArgs(String table, String[] columns) {
        Object[] args = new Object[columns.length + 1];
        args[0] = table;
        System.arraycopy(columns, 0, args, 1, columns.length);
        return args;
    }
}
```

Run:

```bash
cd server
JAVA_HOME="$HOME/dev/tools/jdk-17.0.20.1+1/Contents/Home" \
mvn -pl ruoyi-admin -am -Dtest=QrcodeCustomerIdentitySchemaTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: FAIL，提示 `qrcode_wework_customer` 或新列不存在。

- [ ] **Step 2: 编写 MySQL 5.7 迁移与预检**

迁移必须逐项包含以下结构；预检只查询 `information_schema`，不执行 ALTER：

```sql
create table qrcode_wework_customer (
    id bigint auto_increment primary key,
    tenant_id varchar(20) not null,
    external_userid varchar(128) not null,
    external_userid_hash char(64) not null,
    openid_enc varchar(500) null,
    openid_error varchar(200) null,
    nickname varchar(128) null,
    remark varchar(255) null,
    contact_userid varchar(64) null,
    relation_status varchar(20) not null default 'ADDED',
    first_bind_time datetime null,
    last_seen_time datetime null,
    create_time datetime null,
    update_time datetime null,
    unique key uk_qwwc_tenant_hash (tenant_id, external_userid_hash),
    key idx_qwwc_tenant_user (tenant_id, external_userid)
) engine=innodb default charset=utf8mb4 comment='企业微信顾客身份';

alter table qrcode_wework_bind
    add column customer_id bigint null,
    add column bind_source varchar(20) not null default 'LEGACY',
    add column verified char(1) not null default '1',
    add column contact_userid varchar(64) null,
    add column last_seen_time datetime null,
    add key idx_qwb_code_user (tenant_id, code_id, external_userid_hash);

alter table qrcode_scan_log add column customer_id bigint null;

alter table qrcode_claim_log
    add column bind_id bigint null,
    add column customer_id bigint null,
    add column external_userid_hash char(64) null,
    add key idx_qcl_tenant_user_hash (tenant_id, external_userid_hash),
    add key idx_qcl_bind (bind_id);

alter table qrcode_unique_code
    add column report_merchant_id bigint null,
    add column report_store_id bigint null,
    add column report_operator_type varchar(20) null,
    add column report_operator_id bigint null,
    add column report_operator_name varchar(64) null,
    add column return_flag char(1) not null default '0',
    add column return_time datetime null,
    add column return_order_no varchar(64) null;
```

回填语句按 spec §12.1 执行：历史 hash 为空时使用 `sha2(external_userid,256)`；按租户和 hash 插入顾客；回填 `customer_id`；从最近销售单回填商家/门店；仅对当前 `status='0'` 且存在历史码关联、最近销售单为 `voided/partial_returned` 的码回填退货标记。不要猜测历史操作人和已领取码的退货明细。

- [ ] **Step 3: 应用到测试库并补齐实体**

```bash
mysql -h127.0.0.1 -uroot -p133301 fawrs_test < server/script/sql/fawrs/V33__qrcode_customer_return_identity.sql
```

`QrcodeWeworkCustomer` 使用 `@TableName("qrcode_wework_customer")`、`@TableId(type=IdType.AUTO)` 和 `@Data`；Mapper 继承 `BaseMapper<QrcodeWeworkCustomer>`。其余实体按 Step 1 字段增加同名字段，`returnFlag` 使用 `String`。

两个 clean SQL 在删除绑定前增加：

```sql
delete from qrcode_wework_customer;
```

- [ ] **Step 4: 重跑测试**

Expected: PASS，新表、新列和实体映射可用。再运行 `QrcodeSchemaIntegrationTest`，确认旧索引和全局唯一约束未受影响。

- [ ] **Step 5: 检查差异**

Run: `git diff --check && git status --short`。确认没有改动生产配置或执行 Git 提交。

---

### Task 2: 稳定顾客身份与码关系复用

**Files:**
- Create: `.../qrcode/service/QrcodeCustomerService.java`
- Modify: `.../qrcode/service/QrcodeContactWayService.java`
- Modify: `.../qrcode/service/WeworkCallbackService.java`
- Modify: `.../qrcode/service/QrcodePaymentService.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeCustomerServiceIntegrationTest.java`

**Interfaces:**
- Consumes: Task 1 的顾客表和 `customerId`。
- Produces:

```java
QrcodeWeworkCustomer ensureCustomer(String tenantId, String externalUserid,
                                    String contactUserid, String source);
QrcodeWeworkCustomer findByHash(String tenantId, String externalUseridHash);
QrcodeWeworkBind attach(QrcodeUniqueCode code, QrcodeWeworkCustomer customer,
                        Long intentId, String source);
```

加微或 OAuth 识别成功后，可调用企微 `externalcontact/get` 补全 `nickname/remark/contact_userid`；该调用必须单独 `try/catch`，失败只记录原因，不得回滚顾客、绑定或支付主流程。

- [ ] **Step 1: 写“同一顾客只建一条身份、可关联多个码”的失败测试**

```java
QrcodeWeworkCustomer first = customerService.ensureCustomer(TENANT_A, UID, "staff01", "ADD_EVENT");
QrcodeWeworkCustomer second = customerService.ensureCustomer(TENANT_A, UID, "staff01", "OAUTH_EXISTING");
assertEquals(first.getId(), second.getId());
assertEquals(1, customerMapper.selectCount(new LambdaQueryWrapper<QrcodeWeworkCustomer>()
    .eq(QrcodeWeworkCustomer::getTenantId, TENANT_A)
    .eq(QrcodeWeworkCustomer::getExternalUseridHash, DigestUtil.sha256Hex(UID))));

QrcodeWeworkBind codeOne = customerService.attach(codeOne, first, null, "OAUTH_EXISTING");
QrcodeWeworkBind codeTwo = customerService.attach(codeTwo, first, null, "OAUTH_EXISTING");
assertNotEquals(codeOne.getId(), codeTwo.getId());
assertEquals(first.getId(), codeOne.getCustomerId());
assertEquals(first.getId(), codeTwo.getCustomerId());
```

Expected: FAIL，`QrcodeCustomerService` 不存在。

- [ ] **Step 2: 实现幂等 upsert 与码关系**

先按 `tenant_id + external_userid_hash` 查询；不存在时插入，捕获 `DuplicateKeyException` 后重查。已存在时只更新 `last_seen_time/contact_userid/update_time`，不得覆盖已有 `openidEnc` 和资料。

`attach` 总是创建新的码关系前先查同一 `codeId + customerId`：已存在则更新 `lastSeenTime` 并返回原行，避免 OAuth 每次刷新都新增重复绑定；加微回调仍保留 `intentId` 唯一约束和 `newlyBound` 语义。

- [ ] **Step 3: 接入回调与支付快照**

`QrcodeContactWayService.bindByState` 创建绑定后调用 `ensureCustomer(..., "ADD_EVENT")` 并写入 `customerId/bindSource/verified`。`QrcodePaymentService.ensureOpenid` 成功取得 openid 后，同时更新绑定和顾客的 `openidEnc/openidError`。成功领取写 `QrcodeClaimLog` 时补 `bindId/customerId/externalUseridHash`。

- [ ] **Step 4: 运行测试**

```bash
cd server
JAVA_HOME="$HOME/dev/tools/jdk-17.0.20.1+1/Contents/Home" \
mvn -pl ruoyi-admin -am -Dtest=QrcodeCustomerServiceIntegrationTest,QrcodeClaimOrderIntegrationTest,WeworkClaimIntentIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: PASS；重复企微回调仍不重复发欢迎语。

---

### Task 3: 上报快照、退货标记与统一展示状态

**Files:**
- Create: `.../qrcode/domain/QrcodeDisplayStatus.java`
- Create: `.../qrcode/service/QrcodeCodeStatusResolver.java`
- Modify: `.../qrcode/service/QrcodeReportService.java`
- Modify: `.../sales/service/SaleReturnService.java`
- Modify: `.../qrcode/service/QrcodeRecordService.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeReportIntegrationTest.java`

**Interfaces:**
- Produces:

```java
public enum QrcodeDisplayStatus {
    WAIT_REPORT, RETURNED, WAIT_CLAIM, CLAIMING, CLAIMED, CLAIMED_RETURNED
}

public record ClaimStatusView(QrcodeDisplayStatus status, String reason,
                              boolean claimable, boolean ownerOnlyAmount) {}
```

`QrcodeCodeStatusResolver.resolve(QrcodeUniqueCode code, QrcodePaymentOrder activeOrder)` 返回统一状态；有非终态支付单时为 `CLAIMING`，码为 `2` 且 `returnFlag=1` 时为 `CLAIMED_RETURNED`。

- [ ] **Step 1: 扩展退货失败测试**

在现有退货测试后增加断言：未领取码退货后 `status=0、returnFlag=1、returnOrderNo=退货单号`；再次上报同一码后 `returnFlag=0、returnOrderNo=null、reportOrderNo=新销售单号`。新增“已领取码退货”用例：先将码置为 `2` 并设置 `claimBindId`，退货后仍为 `2`，但 `returnFlag=1`。

Expected: FAIL，当前实体和服务没有退货标记。

- [ ] **Step 2: 修改上报和退货签名**

将退货入口改为：

```java
void rollback(String tenantId, String returnOrderNo,
              List<SaleReturnAssembler.ReturnLine> lines);
```

`SaleReturnService` 传入 `returnOrder.getReturnNo()`。`flipToReported` 写入：

```java
code.setReportMerchantId(order.getMerchantId());
code.setReportStoreId(order.getStoreId());
code.setReportOperatorType(user.getIdentity());
code.setReportOperatorId("staff".equals(user.getIdentity())
    ? user.getSalespersonId() : user.getUserId());
code.setReportOperatorName(user.getDisplayName());
code.setReturnFlag("0");
code.setReturnTime(null);
code.setReturnOrderNo(null);
```

更新 wrapper 同步设置这些字段。退货时先按现有 FIFO 处理无锁的 `REPORTED` 码；若退货数量仍有剩余，再按 ID 升序处理 `CLAIMED` 且 `returnFlag=0` 的码。两类码都写 `returnFlag=1、returnTime=now、returnOrderNo=returnOrderNo`；已领取码不改 `status/claimTime/claimAmount`。任何候选 `REPORTED` 码存在 `claimInflightNo` 时继续抛出“奖励正在发放处理中”。

- [ ] **Step 3: 接入后台派生状态**

`QrcodeRecordService` 的码分页、详情和导出 VO 增加 `displayStatus/returnFlag/returnTime/returnOrderNo/reportOperatorName`。原始 `status` 保留，避免破坏筛选和旧接口。

- [ ] **Step 4: 运行测试**

Run `-Dtest=QrcodeReportIntegrationTest,QrcodeClaimOrderIntegrationTest,QrcodeRecordIntegrationTest`。

Expected: PASS；历史缺少操作人时返回空字符串或“历史数据未记录”，不得伪造。

同时修改 `QrcodeClaimOrderService.markSuccess`：成功翻码时保留 `claim_bind_id` 作为领取人审计和“我的奖品”判定依据，只清空 `claim_inflight_no`，不得再把 `claim_bind_id` 置为 `null`。

---

### Task 4: 取消每人限领并统一最低金额配置

**Files:**
- Create: `.../qrcode/service/QrcodeClaimConfigService.java`
- Modify: `.../qrcode/service/QrcodeActivityService.java`
- Modify: `.../qrcode/service/QrcodePrizeService.java`
- Modify: `.../qrcode/service/QrcodeClaimOrderService.java`
- Modify: `.../qrcode/service/QrcodeLandingService.java`
- Modify: `.../qrcode/service/QrcodeClaimTicketService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/platform/PlatformConfigController.java`
- Modify: `admin/src/views/fawrs/qrcode/index.vue`
- Modify: `admin/src/api/fawrs/qrcode.ts`（仅在类型仍强制 `perUserLimit` 时调整）
- Create migration addition in V33: `per_user_limit=0` 与两个平台参数
- Test: `QrcodeClaimOrderIntegrationTest`

**Interfaces:**
- Produces:

```java
int minimumAmountFen();       // 默认 100，环境变量优先，其次平台配置
int claimTicketHours();      // 默认 24
```

- [ ] **Step 1: 把限领测试改成多码可领**

将 `perUserLimitCountsOnlyActiveOrders` 改为 `sameCustomerCanClaimMultipleCodes`：同一 UID 的两个已上报码分别使用各自票据，两次都返回“领取成功”，两个码各有一笔成功支付单。将 `perUserLimitTwoDoesNotDoubleCountSuccessLogAndOrder` 改为验证同一码重复点击仍只有一笔支付单和一条成功日志。

新增配置测试：平台值为 `150` 时，100 分固定奖保存失败；删除平台配置且无环境覆盖时回落到 100。

Expected: 第一个测试 FAIL，因为当前活动默认限领 1。

- [ ] **Step 2: 删除所有限领判断**

删除 `QrcodeClaimOrderService` 和 `QrcodeLandingService` 中按 `perUserLimit` 统计的代码及不再使用的 `claimLogMapper` 查询；保留单码状态、码锁和 `success_uk` 防重。活动 `create/edit` 始终设置 `perUserLimit=0`，不再向更新对象写请求中的值。

`QrcodeClaimConfigService` 注入 `Environment` 与 `BillingParamService`：环境变量 `FAWRS_INTEGRATION_QRCODE_MIN_REDPACK_FEN` 存在且为 `100～199999` 时优先；否则读取 `qrcode.claim.min_amount_fen`，非法或缺失时使用 100。票据时间读取 `qrcode.claim.ticket_hours`，限制 `1～168`，默认 24。

`PlatformConfigController.save` 对 `qrcode.claim.min_amount_fen` 强制校验整数 `100～199999`，对 `qrcode.claim.ticket_hours` 强制校验整数 `1～168`；非法值抛出 `ServiceException`，不得保存后静默回落。

`QrcodeActivityService` 和 `QrcodePrizeService` 用它替换 `integrationProperties.getQrcode().getMinRedpackFen()`；`QrcodeClaimTicketService` 用 `claimTicketHours()` 替换固定 24 小时。

V33 末尾加入：

```sql
update qrcode_activity set per_user_limit = 0;
insert into fawrs_platform_config(config_key, config_value, remark, update_time)
values ('qrcode.claim.min_amount_fen','100','扫码领奖最低金额（分）',now()),
       ('qrcode.claim.ticket_hours','24','企微欢迎语领取票据有效期（小时）',now())
on duplicate key update config_key = values(config_key);
```

`on duplicate key update config_key=values(config_key)` 只用于不覆盖已有值；若目标 MySQL 版本行为不兼容，改为 `insert ... select ... where not exists`。

- [ ] **Step 3: 删除 Admin 限领控件**

删除表格“限领/人”列、表单项和说明中的“每人限领”；`form` 初始化不再发送 `perUserLimit`。旧请求即使携带该字段也被后端忽略。

- [ ] **Step 4: 运行后端与 Admin 测试/构建**

```bash
cd server
JAVA_HOME="$HOME/dev/tools/jdk-17.0.20.1+1/Contents/Home" \
mvn -pl ruoyi-admin -am -Dtest=QrcodeClaimOrderIntegrationTest,QrcodeClaimIntegrationTest test
cd ../admin
npm run build:prod
```

Expected: 多码测试 PASS，Admin 构建成功。

---

### Task 5: 企微 OAuth、顾客会话与未上报加微

**Files:**
- Create: `.../qrcode/service/QrcodeCustomerSessionService.java`
- Modify: `.../qrcode/service/QrcodeLandingService.java`
- Modify: `.../qrcode/controller/QrcodeLandingController.java`
- Modify: `server/ruoyi-admin/src/main/resources/application.yml`（仅在回调白名单缺少 OAuth 路径时补充）
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeCustomerSessionIntegrationTest.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/WeworkLinkIntegrationTest.java`

**Interfaces:**
- Produces:

```java
record OAuthState(String tenantId, Long codeId, String nonce) {}
String createOAuthState(QrcodeUniqueCode code);
OAuthState consumeOAuthState(String state);
String createSession(Long customerId, String tenantId, String externalUseridHash);
Optional<QrcodeWeworkCustomer> currentCustomer(String sessionId);
```

- [ ] **Step 1: 写 state 防重放和会话隔离测试**

```java
String state = sessionService.createOAuthState(code);
OAuthState parsed = sessionService.consumeOAuthState(state);
assertEquals(code.getId(), parsed.codeId());
assertThrows(ServiceException.class, () -> sessionService.consumeOAuthState(state));

String session = sessionService.createSession(customer.getId(), TENANT_A, hash);
assertEquals(customer.getId(), sessionService.currentCustomer(session).orElseThrow().getId());
assertTrue(sessionService.currentCustomer("forged").isEmpty());
```

Expected: FAIL，类和方法不存在。

- [ ] **Step 2: 用 Redis 实现 state 与会话**

state 使用随机 32 字节 base64url，Redis key 保存 10 分钟，消费时用 `getAndDelete` 原子读取；会话 ID 同样随机，Redis 保存 7 天并在访问时滑动续期。Cookie 名 `fawrs_qr_sid`，`HttpOnly`、`SameSite=Lax`，生产请求为 HTTPS 时设置 `Secure`。

- [ ] **Step 3: 接通授权回跳和落地页**

`/r` 对未到终态的码：已有会话则调用 `customerService.attach` 并按状态展示；无会话且真实企微配置就绪时生成 OAuth state，重定向到现有企微 OAuth 授权地址，`redirect_uri` 指向 `/fawrs/qrcode/wework/oauth`，scope 使用静默授权。

已识别顾客的扫码记录同时写入 `qrcode_scan_log.customer_id`；匿名首次扫码该列保持 `null`，`scanner_id` 继续使用脱敏值。

`oauthCallback` 消费 state，调用现有 `WeworkApiClient.getUserInfo`；取得 `externalUserid` 后 `ensureCustomer(...,"OAUTH_EXISTING")`、创建会话、attach 当前码并 302 回 `/claim?c=...&s=...`。如果本地没有历史顾客/绑定，可先建 `verified=0` 关系；真正下单仍由现有 `ensureOpenid` 转换成功后验证。

未上报分支移到“创建联系我二维码”之前：未上报也展示加微区域；已有顾客时直接显示“已登记，等待门店登记销售”和刷新链接，不调用 `createOrder`。已领取码仍直接显示终态，不强制 OAuth。

- [ ] **Step 4: 运行测试**

Run `-Dtest=QrcodeCustomerSessionIntegrationTest,WeworkLinkIntegrationTest,QrcodeClaimIntegrationTest`。

Expected: PASS；伪造/重复 state 拒绝，原 `c/s` 链接和 Mock `uid` 流程保持可用。

---

### Task 6: “我的奖品”和单码隐私展示

**Files:**
- Create: `.../qrcode/dto/CustomerPrizeView.java`
- Create: `.../qrcode/service/QrcodeCustomerPrizeService.java`
- Modify: `.../qrcode/controller/QrcodeLandingController.java`
- Modify: `.../qrcode/service/QrcodeLandingService.java`
- Create: `.../qrcode/service/QrcodePrizeListRenderer.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeCustomerPrizeServiceTest.java`

**Interfaces:**

```java
public record CustomerPrizeView(Long codeId, String traceCode, String productName,
                                String colorName, String sizeName, String displayStatus,
                                String statusText, Integer amountFen,
                                LocalDateTime claimTime, LocalDateTime returnTime,
                                boolean winnerCurrentCustomer, boolean claimable) {}

List<CustomerPrizeView> list(Long customerId);
```

- [ ] **Step 1: 写多码列表与隐私测试**

构造同一顾客的三个码：`REPORTED`、`CLAIMED` 且 `claimBindId` 属于该顾客、`CLAIMED` 且属于另一顾客。断言列表数量为 3；只有第二张 `winnerCurrentCustomer=true` 且返回金额，第三张金额为 `null`。另构造 `returnFlag=1` 的未领取码，断言状态为 `RETURNED` 且 `claimable=false`。

Expected: FAIL，DTO/service 不存在。

- [ ] **Step 2: 实现列表查询**

通过 `qrcode_wework_bind.customer_id` 找该顾客关联的 code ID，再批量查询码、SKU 展示快照和最近支付单；按 `create_time/id` 倒序。当前码的 `claimBindId` 对应本顾客任一绑定才允许返回金额和奖项名称。不得仅凭会话用户与码的任意绑定关系认定其为领取人。

- [ ] **Step 3: 增加 H5 路由**

`GET /fawrs/qrcode/prizes` 无会话时跳转 OAuth；有会话时由 `QrcodePrizeListRenderer` 输出移动端正序卡片，包含商品、状态、溯源码、领取/退货时间和“查看详情”。`GET /fawrs/qrcode/claim/result` 接受会话 `codeId` 或票据 `token`，返回 `{status,statusText,channelStatus,amountFen,packageInfo}`；不属于当前顾客/票据时返回 403，且 `packageInfo` 只返回给支付单绑定顾客。

- [ ] **Step 4: 运行测试**

Run `-Dtest=QrcodeCustomerPrizeServiceTest,QrcodeClaimOrderIntegrationTest`。Expected PASS。

---

### Task 7: 完整身份权限与后台审计展示

**Files:**
- Create: `server/script/sql/fawrs/V33__qrcode_customer_return_identity.sql` 中菜单段
- Modify: `.../qrcode/controller/QrcodeRecordController.java`
- Modify: `.../qrcode/service/QrcodeRecordService.java`
- Modify: `admin/src/api/fawrs/qrcodeRecord.ts`
- Modify: `admin/src/views/fawrs/qrcode/components/ClaimRecordTab.vue`
- Modify: `admin/src/views/fawrs/qrcode/components/CodeDetailDrawer.vue`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeRecordIntegrationTest.java`

**Interfaces:**

```java
@GetMapping("/identity")
@SaCheckPermission("fawrs:qrcode:identity")
R<Map<String,Object>> identity(@RequestParam String type, @RequestParam Long recordId);
```

- [ ] **Step 1: 写权限与脱敏测试**

无 `fawrs:qrcode:identity` 的角色调用 `/identity` 应返回 403；有权限但请求其他门店数据范围的记录也必须拒绝。领取分页和导出仍只包含 `externalUseridMasked`，不得出现完整 UID。

Expected: FAIL，接口和权限不存在。

- [ ] **Step 2: 增加菜单和授权**

```sql
insert into sys_menu(menu_id, menu_name, parent_id, order_num, path, component,
    query_param, is_frame, is_cache, menu_type, visible, status, perms, icon,
    create_dept, create_by, create_time, remark)
values (901303, '顾客完整身份', 9013, 3, '', null, null, 1, 0, 'F', '0', '0',
        'fawrs:qrcode:identity', '#', null, 1, now(), '查看企微顾客完整external_userid');
```

将 901303 加入包含 9013 的租户套餐；只授予各租户 `role_key='admin'` 且已有活码菜单的角色。预检若发现 901303 已占用则停止，不覆盖。

- [ ] **Step 3: 实现独立身份接口**

按 `type=claim|payment|bind` 查询记录，先执行与记录分页相同的租户和商家/门店数据范围校验，再通过 `customer_id` 或 `bind_id` 读取顾客。返回 `externalUserid、nickname、remark、contactUserid`；历史无关联时返回明确的“未保存完整身份”。使用 `@Log(title="溯源顾客身份", businessType=BusinessType.OTHER)`，不得在日志中记录响应体。

- [ ] **Step 4: 修改 Admin**

领取记录、支付记录和码详情增加“查看身份”按钮，仅 `v-hasPermi="['fawrs:qrcode:identity']"` 时显示；点击后调用独立接口并在对话框展示。码详情增加退货标记、上报门店/操作人和渠道状态。导出逻辑不变。

- [ ] **Step 5: 验证**

运行 `QrcodeRecordIntegrationTest` 和 `npm run build:prod`。Expected PASS。

---

### Task 8: 全量回归、种子与文档

**Files:**
- Modify: `docs/PRD.md`
- Modify: `docs/API.md`
- Modify: `docs/DATA-DICTIONARY.md`
- Modify: `docs/DEPLOY.md`
- Regenerate: `server/script/sql/fawrs/fawrs-oem-seed.sql`

- [ ] **Step 1: 运行活码相关全部测试**

```bash
cd server
JAVA_HOME="$HOME/dev/tools/jdk-17.0.20.1+1/Contents/Home" \
mvn -pl ruoyi-admin -am -Dtest='Qrcode*,Wework*' \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: 0 failures、0 errors。若旧测试仍断言“每用户限领”，必须按新规格修改，不得恢复旧逻辑。

- [ ] **Step 2: 构建后端和前端**

```bash
cd server
JAVA_HOME="$HOME/dev/tools/jdk-17.0.20.1+1/Contents/Home" mvn -DskipTests package
cd ../admin && npm run build:prod
cd ../app && npm run build:h5
```

Expected: 三个构建均成功；员工 App 无代码改动时也执行 H5 构建确认接口兼容。

- [ ] **Step 3: 更新文档和 OEM 种子**

PRD 将“每用户每活动限领”改为“一码一次、不按人额外限次”；数据字典记录 V33 新字段；部署文档要求先执行 `qrcode-v33-preflight.sql`，再执行 V33，并提醒生产若未执行 V32 必须先核对 V32。OEM 种子按项目既有生成命令重新生成，不手工改导出数据。

- [ ] **Step 4: 最终自查**

Run `git diff --check`、`git status --short`、`git diff --stat`。逐项对照 spec §5～§10 和 §15；确认没有实现新版转账、没有自动提交，也没有把生产密钥写入仓库。
