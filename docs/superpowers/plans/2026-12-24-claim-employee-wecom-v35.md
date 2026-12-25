# 领奖员工归属与企业微信校验 V35 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让每笔销售上报和每个溯源码都有可审计的领奖归属员工，并在活动开启时只允许添加了该员工的顾客领奖。

**Architecture:** 上报时由 `SaleReportContextResolver` 统一解析门店和归属，`QrcodeReportService` 将归属快照写入码表；支付前由 `QrcodeStaffWecomService` 校验 `externalcontact/get.follow_user`，落地页和领取接口共用同一判定。后台改派使用独立权限、行锁、支付单前置检查和逐码审计。

**Tech Stack:** Java 17 编译目标、Spring Boot 3、MyBatis-Plus、MySQL 5.7、Redis、JUnit 5/Mockito、Vue 3/Element Plus、uni-app。

## Global Constraints

- 租户是企业；商家属于企业，门店属于商家，店员属于门店；不得重新引入“批发商”登录层级。
- `staff` 强制归属本人；`store` 依次使用显式员工、`store.account_salesperson_id`、空；`merchant` 必须传 `storeId`，只使用显式员工，未选择则为空。
- 领奖归属与销售业绩 `salespersonIds` 相互独立；归属人可以不在业绩列表中。
- 无法确定归属时不阻断销售上报；只有开启当前员工企微强校验后才在领奖时拦截。
- 支付单一旦创建，普通页面不得补录或改派；批量改派必须全成功或全回滚。
- `wecom_staff_check` 默认 `0`；`mall_mode` 在 V35 只允许 `OFF`，拒绝 `SHADOW/STRICT/LOOSE` 请求。
- 不实现平台共享商城数据源、企业 `mall_mch_id`、JDBC 商城网关、分销写入、待绑定或定时补绑。
- 不修改商城 PHP，不做真实付款，不提交或回显任何密钥；`unionid/openid/external_userid` 不明文写入日志。
- `baotuxiong` 是正式数据：只做增量迁移和可靠历史回填，不清理、不重置、不改码状态。
- 未经用户再次明确要求，不 commit、不 push、不部署生产。

---

### Task 1: V35 数据结构、预检与可靠回填

**Files:**
- Create: `server/script/sql/fawrs/V35__claim_owner_wecom.sql`
- Create: `deploy/qrcode-v35-preflight.sql`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/org/domain/Salesperson.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/org/domain/Store.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeActivity.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeUniqueCode.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeClaimLog.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeAddIntent.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeWeworkCustomer.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/TenantWeworkConfig.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeClaimOwnerSchemaIntegrationTest.java`

**Interfaces:**
- Produces: `claim_salesperson_id/claim_owner_source/claim_owner_assigned_by/claim_owner_assigned_time`；`wecom_staff_check/mall_mode`；`wecom_userid/wecom_qr_url/account_salesperson_id`；`qrcode_claim_owner_log`；权限 `901304/fawrs:qrcode:claimOwner:edit`。
- Produces: `QrcodeUniqueCode.getClaimSalespersonId()`、`QrcodeActivity.getWecomStaffCheck()`、`getMallMode()` 供后续任务使用。

- [ ] **Step 1: 写结构测试并确认 RED**

使用 `JdbcTemplate` 查询 `information_schema.columns` 和菜单表，断言上述字段、审计表、`901304` 存在，并断言 `qrcode_activity.mall_mode` 默认值为 `OFF`。先只运行该测试，预期因表/列不存在失败。

```java
Integer columnCount = jdbcTemplate.queryForObject("""
    select count(*) from information_schema.columns
    where table_schema = database() and table_name = 'qrcode_unique_code'
      and column_name in ('claim_salesperson_id','claim_owner_source',
                          'claim_owner_assigned_by','claim_owner_assigned_time')
    """, Integer.class);
assertEquals(4, columnCount);
assertEquals("OFF", jdbcTemplate.queryForObject(
    "select column_default from information_schema.columns " +
    "where table_schema=database() and table_name='qrcode_activity' and column_name='mall_mode'",
    String.class));
```

- [ ] **Step 2: 编写预检和迁移**

预检必须检查 `901304` 是否被其他菜单占用、目标列是否已存在、`qrcode_claim_owner_log` 是否已存在；发现同名异义或菜单占用时停止，不覆盖现有数据。迁移使用普通 `ALTER TABLE`，重复执行前必须按预检跳过已存在项。

```sql
alter table salesperson
  add column wecom_userid varchar(128) null comment '企业微信成员userid',
  add column wecom_qr_url varchar(512) null comment '员工联系我二维码兜底地址';

alter table store
  add column account_salesperson_id bigint null comment '店长账号默认领奖归属店员';

alter table qrcode_activity
  add column wecom_staff_check char(1) not null default '0',
  add column mall_mode varchar(16) not null default 'OFF';

alter table qrcode_unique_code
  add column claim_salesperson_id bigint null,
  add column claim_owner_source varchar(20) null,
  add column claim_owner_assigned_by bigint null,
  add column claim_owner_assigned_time datetime null,
  add key idx_quc_claim_owner (tenant_id, claim_salesperson_id);
```

审计表字段：`id,tenant_id,code_id,report_order_no,old_salesperson_id,new_salesperson_id,owner_source,change_reason,operator_id,operator_name,trace_no,create_time`，索引 `(tenant_id,code_id,id)` 与 `(tenant_id,report_order_no,id)`。

历史回填只匹配可靠的员工上报：

```sql
update qrcode_unique_code c
join salesperson s
  on s.id = c.report_operator_id
 and s.store_id = c.report_store_id
 and s.tenant_id = c.tenant_id
set c.claim_salesperson_id = s.id,
    c.claim_owner_source = 'BACKFILL',
    c.claim_owner_assigned_time = now()
where c.report_operator_type = 'staff'
  and c.claim_salesperson_id is null;
```

不要回填 `merchant/store` 或无法匹配的数据。菜单 SQL 将 `901304` 加入包含 `9013` 的 `sys_tenant_package`，并只自动授予已有活码菜单的租户 `admin` 角色；不授予 demo 只读角色。

- [ ] **Step 3: 应用到本地测试库并运行 GREEN**

对 `fawrs_test` 执行 V35，再运行：

```bash
mvn -f server/pom.xml -pl ruoyi-admin -am \
  -Dtest=QrcodeClaimOwnerSchemaIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false -DskipTests=false test
```

预期 `BUILD SUCCESS`。开发库 `fawrs` 只在需要联调时执行同一迁移；生产不得由应用自动执行 DDL。

---

### Task 2: 销售上报解析门店、归属和员工资料

**Files:**
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/service/SaleReportContext.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/service/SaleReportContextResolver.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/dto/SaleSubmitBody.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/controller/StoreSaleController.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/service/SaleService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeReportService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/org/service/SalespersonService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/org/controller/SalespersonController.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/org/controller/StoreController.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/org/controller/StoreOrgController.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/org/controller/StoreContextController.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/ClaimOwnerReportIntegrationTest.java`

**Interfaces:**
- Produces:

```java
public record SaleReportContext(Store store, Salesperson claimOwner, String ownerSource) {}

public SaleReportContextResolver {
    public SaleReportContext resolve(StoreLoginUser user, Long requestedStoreId,
                                     Long requestedClaimSalespersonId);
}
```

- Produces: `POST /store-api/sale/submit` 接受 `storeId`、`claimSalespersonId`；`GET /store-api/org/store/list` 返回当前商家的启用门店；`GET /store-api/org/salesperson/list?storeId=` 允许商家使用并校验门店归属。
- Produces: `PUT /fawrs/org/salesperson/profile/{storeId}/{id}` 保存 `wecomUserId/wecomQrUrl`；`PUT /fawrs/org/store/claim-owner/{storeId}/{id}` 保存店长默认归属。

- [ ] **Step 1: 写身份矩阵集成测试并确认 RED**

复用 `/sql/fawrs-sale-seed.sql` 与清理脚本，测试以下真实 HTTP 行为：

```java
assertEquals(900001L, code.getClaimSalespersonId());
assertEquals("SELF", code.getClaimOwnerSource());
```

用例：店员传其他员工 ID 仍为本人；店长默认取 `account_salesperson_id`；店长显式选择优先；商家不传 `storeId` 返回业务错误；商家传自己门店和员工成功；商家传其他商家门店返回 403；归属人与 `salespersonIds` 多选互不影响。测试先以当前“商家只读/无归属字段”实现运行，预期失败。

- [ ] **Step 2: 实现统一解析器**

`resolve` 先确定门店并校验 `tenantId/merchantId/status`，再按身份解析归属。目标员工必须满足 `tenantId + storeId + status='0'`。`staff` 忽略客户端门店和归属并取本人；`store` 忽略客户端门店；`merchant` 的 `storeId` 必填且必须属于 `user.merchantId`。

`SaleService.submit` 使用 `context.store().getId()/getMerchantId()` 创建订单，`resolveSalespersons` 也使用该门店；`qrcodeReportService.bindAndFlip` 增加 `ClaimOwnerAssignment` 参数。新增独立 record：

```java
public record ClaimOwnerAssignment(Long salespersonId, String source,
                                   Long assignedBy, LocalDateTime assignedTime) {}
```

无归属时传 `new ClaimOwnerAssignment(null, null, user.getUserId(), now)`；更新码时同时写入四个归属字段。后续员工调岗不影响历史码。

- [ ] **Step 3: 开放商家代报和员工资料接口**

`StoreSaleController.submit` 允许 `MERCHANT/STORE/STAFF`，退货仍只允许 `STORE/STAFF`。商家门店列表只返回本人名下 `status='0'` 门店；商家员工列表必须传 `storeId`。后台资料更新先复用 `checkStoreVisible`，并校验 URL 中门店与员工真实归属；店长默认档案必须属于该门店。

- [ ] **Step 4: 定向回归**

运行 `ClaimOwnerReportIntegrationTest`、`SaleFlowIntegrationTest`、`QrcodeReportIntegrationTest`、`StoreOrgApiIntegrationTest`，预期全部通过；若旧测试断言商家提交被拒，只调整该过期断言，不放宽跨商家校验。

---

### Task 3: 支付前补录/改派、审计与记录展示

**Files:**
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeClaimOwnerLog.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/mapper/QrcodeClaimOwnerLogMapper.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/dto/QrcodeClaimOwnerBody.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeClaimOwnerService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/controller/QrcodeRecordController.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/dto/QrcodeCodeView.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/dto/QrcodeCodeDetailView.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeRecordService.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/ClaimOwnerReassignIntegrationTest.java`

**Interfaces:**
- Produces: `POST /fawrs/qrcode/record/claim-owner/batch`，权限 `fawrs:qrcode:claimOwner:edit`。
- Consumes body: `codeIds: List<Long>`、`reportOrderNo: String`、`claimSalespersonId: Long`、`reason: String`；`codeIds` 与 `reportOrderNo` 必须且只能提供一种。
- Produces: `int reassign(QrcodeClaimOwnerBody body)`，返回更新码数；详情返回 `claimOwnerLogs`。

- [ ] **Step 1: 写批量与支付单阻断测试并确认 RED**

构造同店两个已上报码、目标员工和另店员工。验证：空原因拒绝；跨店员工拒绝；跨数据范围拒绝；按 `codeIds` 和按 `reportOrderNo` 均更新并生成逐码审计；任一批次含已有支付单的码时整批不变；已领奖码拒绝。

```java
assertThrows(ServiceException.class, () -> service.reassign(bodyWithPaymentOrder));
assertEquals(oldOwner, codeA.getClaimSalespersonId());
assertEquals(oldOwner, codeB.getClaimSalespersonId());
```

- [ ] **Step 2: 实现事务性批量改派**

在事务内用 `select ... for update` 锁定目标码；按 `reportOrderNo` 查询时通过 `sale_order_qrcode` 找码。逐码验证当前数据范围、同一 `reportStoreId`、状态非已领奖、`claimInflightNo` 为空且不存在任何 `qrcode_payment_order`。调用 `userScopeService.checkStoreVisible` 叠加商家/门店范围。

所有校验通过后批量更新 `claim_salesperson_id`、`claim_owner_source='MANUAL_FIX'`、操作人和时间，并为每码插入审计。`traceNo` 使用一次 UUID，操作人取 `LoginHelper`。

- [ ] **Step 3: 记录查询适配**

码列表返回 `claimSalespersonId/claimSalespersonName/claimOwnerSource/claimOwnerAssignedTime`；详情额外返回 `claimOwnerLogs`，其中操作人、原因、原/新员工和时间可读。员工姓名通过本任务已有的 `SalespersonMapper` 批量查询，不逐码 N+1。

- [ ] **Step 4: 运行定向测试**

运行 `ClaimOwnerReassignIntegrationTest` 与 `QrcodeRecordIntegrationTest`，预期通过；同时验证无 `901304` 权限的租户管理员不能调用改派接口。

---

### Task 4: 企业微信当前员工校验、UnionID 留存与指定员工二维码

**Files:**
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/WeworkApiClient.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeStaffWecomService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeContactWayService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/WeworkCallbackService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeCustomerService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeSecretService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeLandingService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodePaymentService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeClaimOrderService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeActivityService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/dto/WeworkConfigBody.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/TenantWeworkConfigService.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/StaffWecomPolicyTest.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/StaffWecomClaimIntegrationTest.java`

**Interfaces:**
- Produces:

```java
public record WeworkExternalContact(String externalUserid, String unionid,
                                    Set<String> followUserIds) {}

public record StaffCheckResult(boolean passed, String result, String reason,
                               Salesperson staff) {}

public WeworkExternalContact getExternalContact(TenantWeworkConfig config,
                                                 String externalUserid);
public StaffCheckResult check(QrcodeUniqueCode code, QrcodeActivity activity,
                              String externalUserid);
```

- Consumes: `activity.wecomStaffCheck`、`code.claimSalespersonId`、`salesperson.wecomUserId/wecomQrUrl`、`qrcode_add_intent.claimSalespersonId`。
- Produces: `contactWayService.createOrReuse(code, claimSalespersonId)`；旧的 `createOrReuse(code)` 保留并委托 `null`，供关闭校验时使用。

- [ ] **Step 1: 写判定单元测试并确认 RED**

用真实策略方法覆盖：关闭返回 `DISABLED`；开启但归属为空返回 `OWNER_MISSING`；员工未配置 userid 返回 `STAFF_MAPPING_MISSING`；`follow_user=[B]` 而归属 A 返回 `NOT_FOLLOWING`；`[A,B]` 返回 `PASS` 且保存 unionid；API 异常返回 `IDENTITY_ERROR`。先运行并确认因类不存在而失败。

- [ ] **Step 2: 实现 API 与支付前守卫**

`WeworkApiClient.getExternalContact` 调用 `/cgi-bin/externalcontact/get?external_userid=...`，解析 `external_contact.unionid` 和 `follow_user[].userid`，复用 token 失效重试与错误处理。`QrcodeStaffWecomService` 在 `TenantHelper.dynamic(code.tenantId)` 内读取员工和配置。

`QrcodePaymentService.claim` 在 Redis 领取锁内、`ensureOpenid`、`redpackService.assertReady` 和 `orderService.createOrder` 之前调用守卫。拦截时不冻结预算、不占奖品、不创建支付单；拒绝日志保存 `claimSalespersonId` 与 `wecomStaffResult`。

`unionid` 非空时使用 AES 加密写入 `qrcode_wework_customer.unionid_enc`，同时写 SHA-256、`openPlatformAppid` 和获取时间；没有 `openPlatformAppid` 时只保存密文/哈希并将 appid 留空，不猜测开放平台账号。

- [ ] **Step 3: 落地页和添加事件使用同一员工**

活动开启时，`QrcodeLandingService` 在加微入口和领取预检中调用同一守卫。`NOT_FOLLOWING` 时优先为归属员工创建带 `state` 的“联系我”二维码，失败则使用 `wecomQrUrl` 兜底；不能伪称添加成功。其他阻断显示明确文案。

`createOrReuse` 将 `claimSalespersonId` 写入 intent，企微添加回调把该员工写入 customer/bind 的 `contactUserid`，欢迎语仍发送一次性 ticket。重复事件不重复发链接、不创建支付单。老顾客通过 OAuth/会话识别后实时查询 `follow_user`，通过则直接显示领取按钮，不依赖 `welcome_code`，不实现群发。

- [ ] **Step 4: 活动与企微配置校验**

`QrcodeActivityService` 将空 `wecomStaffCheck` 规范为 `0`，只接受 `0/1`；`mallMode` 空值规范为 `OFF`，其他值在 V35 直接拒绝。新建和编辑都显式保存这两个字段。`WeworkConfigBody` 在 record 末尾增加 `openPlatformAppid`，保留现有构造器；配置查看不回传任何 secret 明文。

- [ ] **Step 5: 真实 HTTP 桩集成回归**

扩展本地 `HttpServer` 桩的 `/cgi-bin/externalcontact/get`，分别返回 `follow_user` 含 A、只含 B 和 errcode 故障。验证 A 可进入创建支付单，B 不创建支付单且预算不变，故障在活动开启时拦截；活动关闭时不调用当前员工判定，原有 Mock/真实身份链路保持原样。

---

### Task 5: Admin 员工资料、活动开关、归属展示与改派入口

**Files:**
- Modify: `admin/src/api/fawrs/types.ts`
- Modify: `admin/src/api/fawrs/store.ts`
- Modify: `admin/src/api/fawrs/qrcodeRecord.ts`
- Create: `admin/src/api/fawrs/qrcodeClaimOwner.ts`
- Modify: `admin/src/views/fawrs/store/index.vue`
- Modify: `admin/src/views/fawrs/qrcode/index.vue`
- Modify: `admin/src/views/fawrs/qrcode/components/CodeDetailDrawer.vue`
- Modify: `admin/src/views/fawrs/qrcode/components/CodeRecordTab.vue`
- Modify: `admin/src/views/fawrs/wework/config.vue`
- Test: `admin/src/views/fawrs/qrcode/claimOwnerFormat.test.ts`

**Interfaces:**
- Consumes: Task 2/3/4 的 HTTP 接口与字段。
- Produces: 员工弹窗可编辑企微 userid/二维码并设为店长默认；活动表单有“校验当前领奖员工”开关；码详情显示归属员工、来源、改派审计，并在有 `fawrs:qrcode:claimOwner:edit` 权限且无支付单时允许改派。

- [ ] **Step 1: 先写来源文案与可改派判断测试**

新增纯函数 `claimOwnerSourceText(source)` 和 `canEditClaimOwner(detail)`，覆盖 `SELF/STORE_DEFAULT/SELECTED/BACKFILL/MANUAL_FIX/null`、存在任意支付单、已领奖和无权限。先运行 Vitest 确认 RED，再实现。

```ts
expect(canEditClaimOwner({ paymentOrders: [], code: { status: '1' } }, true)).toBe(true)
expect(canEditClaimOwner({ paymentOrders: [{ id: 1 }], code: { status: '1' } }, true)).toBe(false)
expect(canEditClaimOwner({ paymentOrders: [], code: { status: '2' } }, true)).toBe(false)
```

- [ ] **Step 2: 门店与员工资料**

店员表格增加“企微成员”“店长默认”状态和“领奖资料”操作；对话框编辑 `wecomUserId/wecomQrUrl`。`设为店长默认` 调用 `/fawrs/org/store/claim-owner/{storeId}/{id}`，与现有“业绩默认店员”按钮分开，文案不得混淆。

- [ ] **Step 3: 活动、码详情和审计**

活动编辑表单增加 `wecomStaffCheck` 开关，默认关闭，并显示“顾客必须添加本单领奖归属员工；关闭后仍需原有企微付款身份”。不展示可选择的商城模式，提交固定 `mallMode: 'OFF'`。

码列表增加“领奖员工”列；详情展示来源和改派时间。改派对话框选择本门店在岗员工并必填原因，提交后重新加载详情。`reportOrderNo` 批量入口调用同一 API，成功后提示更新码数。审计列表展示原员工、新员工、原因、操作人和时间。

- [ ] **Step 4: 企微开放平台 AppID**

企微配置页增加可选 `openPlatformAppid`，说明“用于保存 unionid 的开放平台主体应用 AppID；须与商城小程序同属一个开放平台账号”。保存和回显使用现有配置接口，不涉及 secret。

- [ ] **Step 5: 前端验证**

运行新增 Vitest 与 `npm run build:prod`（若项目脚本名为 `build`，以 `admin/package.json` 为准），预期构建成功且无 TypeScript 错误。

---

### Task 6: 员工端 H5/小程序商家代报与归属选择

**Files:**
- Create: `app/src/components/ClaimOwnerPicker.vue`
- Modify: `app/src/api/types.ts`
- Modify: `app/src/api/org.ts`
- Modify: `app/src/api/sale.ts`
- Create: `app/src/api/store.ts`
- Modify: `app/src/pages/sale/scan.vue`
- Modify: `app/src/pages/sale/ocr.vue`
- Modify: `app/src/pages/index/index.vue`
- Test: `app/src/utils/claimOwner.test.ts`（仅提取纯展示/请求参数逻辑；若 app 无测试运行器则不新增依赖，改用 TypeScript 构建验证）

**Interfaces:**
- Consumes: `GET /store-api/org/store/list`、`GET /store-api/org/salesperson/list?storeId=`。
- Produces: `submitSale(requestId, source, items, options?: { salespersonIds?: number[]; storeId?: number; claimSalespersonId?: number })`。

- [ ] **Step 1: 实现共享选择组件**

组件属性：`identity`、`stores`、`staff`、`storeId`、`claimSalespersonId`。商家先选门店再选员工，未选门店不得提交；店长选项包含“使用店长默认归属”和本店员工；店员显示“本人”且不可改。组件不把 URL、员工 ID 或门店 ID 当作可信权限依据，最终由服务端校验。

- [ ] **Step 2: 接入扫码和 OCR 提交**

`scan.vue` 删除“商家只读不可提交”的限制和禁用状态；`ocr.vue` 同样允许商家代报。切换门店时清空已选员工并重新加载员工列表。提交时传 `storeId` 与 `claimSalespersonId`，业绩多选仍使用原 `salespersonIds`。首页商家公告改为“可选择名下门店代报销售、查询单据”。

- [ ] **Step 3: 构建验证**

```bash
PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH" npm --prefix app run build:h5
PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH" npm --prefix app run build:mp-weixin
```

预期两个命令均成功；检查 H5 产物引用 `/h5/assets/`，不得退化为根路径 `/assets/`。

---

### Task 7: 全量回归、迁移说明与部署包边界

**Files:**
- Modify: `docs/DATA-DICTIONARY.md`
- Modify: `docs/DEPLOY.md`
- Modify: `docs/GO-LIVE-CHECKLIST.md`
- Create: `deploy/out/fawrs-v35-<date>/README.md`（仅在实际打包时）

- [ ] **Step 1: 运行后端定向与全量测试**

先运行 V35 相关测试，再运行 `fawrs-business`、`demo-erp` 和 `ruoyi-admin` 全量测试。已知 `QrcodeRecordIntegrationTest.fullIdentity...` 若因测试库缺少 `901303` 失败，保留测试内幂等补授权修复，并确认 `901304` 也由 V35 正确授权。记录 Surefire 实际数量，不得把一个失败说成全部通过。

- [ ] **Step 2: 在正式数据结构副本验证迁移**

使用 `baotuxiong` 对应生产库的结构副本执行 preflight 和 V35，统计：总已上报码数、可靠员工回填数、空归属数、无法匹配数、已有支付单码数。不得在验证中更新生产数据，不得清空或重置任何租户。

- [ ] **Step 3: 更新上线顺序和验收口径**

文档明确：先执行 V35，再发布后端和前端；新开关默认关闭；上线后先补员工企微 userid、店长默认归属并抽查历史码；确认支付单创建前才允许普通改派。真实企微 `externalcontact/get`、欢迎语和 `unionid` 必须由企业真实账号验收，测试桩通过不等于真实微信联调通过。

- [ ] **Step 4: 汇总与交付**

报告实际修改文件、测试结果、构建产物、SQL 和未执行的部署动作。用户尚未要求提交或推送时，保持工作区可审查；`fawrs-wechat-hardening-20261224` 与 V35 由用户后续统一部署，不声称生产已经包含任一版本。

## Self-Review 结论

- 覆盖 §5 归属矩阵/快照/改派、§6 当前员工与新老顾客、§8 配置、§13 测试和 §14 的 V35 上线边界。
- 商城 `mch_id`、共享数据源、`SHADOW/STRICT/LOOSE`、分销关系和补绑均明确排除在 V35 外。
- `ClaimOwnerAssignment`、`SaleReportContext`、`StaffCheckResult` 和前端 `submitSale` options 在各任务中使用同一名称与参数顺序。
- 权限统一为 `901304/fawrs:qrcode:claimOwner:edit`；业绩默认店员与领奖默认员工是两个不同字段，不复用 `is_default`。
