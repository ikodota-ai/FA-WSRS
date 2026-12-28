# 溯源码周期、逐码退货与售后中心（阶段 A）实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在不改变印刷二维码和 URL 的前提下，支持同一溯源码多轮销售/领奖、逐码退货、退货后重新激活，并提供独立售后查询页面。

**Architecture:** 新增 `qrcode_code_cycle` 作为每轮销售的权威关系，码主表继续保存兼容状态。支付单、领取日志和退货码明细关联周期；顾客状态解析只读取当前周期。退货由“按数量猜测”改为“按具体码选择”，历史无精确码明细的订单保留受限兼容路径。

**Tech Stack:** Java 17、Spring Boot 3、MyBatis-Plus、MySQL 5.7、Vue 3 + Element Plus、uni-app、JUnit 5/Mockito、Vitest。

## Global Constraints

- 数据库按 MySQL 5.7 语法编写，不使用函数索引、部分索引、CHECK 约束或 CTE。
- 不修改正式租户 `952446` / `baotuxiong` 的商品、码、领取或支付测试数据；生产 SQL 必须经用户确认后执行。
- 保持溯源码 `c/s` URL、签名算法、二维码图片和打印模板兼容。
- 不触碰工作区已有的部署脚本、凭证文档、企微加解密文件等无关改动；只暂存本计划明确列出的文件。
- 未经用户明确要求，不执行 `git commit`、`git push` 或创建部署包。
- 金额继续使用 `BigDecimal` / `decimal(12,2)`；支付金额使用整数分。
- 后端测试使用 `@Tag("dev")`；优先运行定向测试，再运行模块测试和前端构建。
- 新菜单权限必须同时进入租户套餐和现有管理员角色；不得靠硬编码租户号或账号实现数据范围。

---

## File Structure

| 责任 | 文件 |
|---|---|
| 表结构、历史基线、菜单 | `server/script/sql/fawrs/V36__code_cycle_after_sales.sql` |
| 上线前结构检查 | `deploy/qrcode-v36-preflight.sql` |
| 周期实体/Mapper | `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeCodeCycle.java`、`server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/mapper/QrcodeCodeCycleMapper.java` |
| 退货码明细/操作日志 | `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/domain/SaleReturnCode.java`、`server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/mapper/SaleReturnCodeMapper.java`、`server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeCodeOperationLog.java`、`server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/mapper/QrcodeCodeOperationLogMapper.java` |
| 周期创建与当前周期 | `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeCycleService.java` |
| 退货码选择 | `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/service/SaleReturnCodePlanner.java` |
| 退货码状态流转 | `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeReturnService.java` |
| 售后查询 | `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/service/AfterSaleQueryService.java`、`server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/controller/AfterSaleController.java`、`server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/dto/AfterSaleQuery.java`、`server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/dto/AfterSaleOrderView.java`、`server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/dto/AfterSaleCodeView.java` |
| 管理端 | `admin/src/api/fawrs/afterSale.ts`、`admin/src/views/fawrs/aftersale/index.vue`、`admin/src/views/fawrs/aftersale/afterSaleUtils.ts` |
| 门店端 | `app/src/api/sale.ts`、`app/src/api/types.ts`、`app/src/pages/sale/detail.vue` |

---

### Task 1: V36 数据结构、历史基线和实体

**Files:**
- Create: `server/script/sql/fawrs/V36__code_cycle_after_sales.sql`
- Create: `deploy/qrcode-v36-preflight.sql`
- Create: four domain/mapper pairs listed in File Structure
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeUniqueCode.java`、`server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodePaymentOrder.java`、`server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeClaimLog.java`、`server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeAddIntent.java`、`server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeScanLog.java`

**Interfaces:**
- Produces: `QrcodeCodeCycle` with constants `STATUS_REPORTED`, `STATUS_CLAIMED`, `STATUS_RETURNED`, `REWARD_NONE`, `REWARD_FAILED`, `REWARD_SUCCESS`, `BASELINE_NO`, `BASELINE_YES`.
- Produces: `SaleReturnCode` fields `returnId`, `returnItemId`, `orderId`, `orderItemId`, `codeId`, `cycleId`, `uniqueValue`.
- Produces: `QrcodeCodeOperationLog` fields `codeId`, `cycleId`, `action`, `reason`, `operatorId`, `operatorName`, `createTime`.

- [ ] **Step 1: 写结构预检 SQL**

查询 `information_schema.tables/columns/statistics`，仅检查本次对象是否已存在，不做 DDL。至少覆盖：

```sql
select table_name, column_name
from information_schema.columns
where table_schema = database()
  and ((table_name = 'qrcode_unique_code' and column_name = 'current_cycle_id')
    or (table_name = 'qrcode_payment_order' and column_name = 'cycle_id')
    or (table_name = 'qrcode_claim_log' and column_name = 'cycle_id')
    or (table_name = 'qrcode_add_intent' and column_name = 'cycle_id')
    or (table_name = 'qrcode_scan_log' and column_name = 'cycle_id'));

select table_name from information_schema.tables
where table_schema = database()
  and table_name in ('qrcode_code_cycle', 'sale_return_code', 'qrcode_code_operation_log');
```

预期：所有结果为空。若非空，停止并核对是否有并行迁移，不重复执行 `ALTER`。

- [ ] **Step 2: 编写迁移主体**

迁移包含以下 DDL 的完整字段、注释和索引：

```sql
create table qrcode_code_cycle (
    id                     bigint auto_increment primary key,
    tenant_id              varchar(20) not null,
    code_id                bigint not null,
    cycle_no               int not null,
    order_id               bigint not null,
    order_item_id          bigint not null,
    order_qrcode_id        bigint not null,
    status                 varchar(16) not null default 'REPORTED',
    reward_outcome         varchar(16) null,
    report_salesperson_id  bigint null,
    report_merchant_id     bigint null,
    report_store_id        bigint null,
    report_operator_type   varchar(20) null,
    report_operator_id     bigint null,
    report_operator_name   varchar(64) null,
    report_time            datetime null,
    return_id              bigint null,
    return_order_no        varchar(64) null,
    return_time            datetime null,
    baseline_flag          char(1) not null default '0',
    create_time            datetime null,
    update_time            datetime null,
    unique key uk_qcc_code_cycle (code_id, cycle_no),
    unique key uk_qcc_order_qrcode (order_qrcode_id),
    key idx_qcc_order (tenant_id, order_id),
    key idx_qcc_staff_time (tenant_id, report_salesperson_id, report_time),
    key idx_qcc_return (return_id)
) engine=innodb default charset=utf8mb4 comment='溯源码销售周期';

create table sale_return_code (
    id              bigint auto_increment primary key,
    tenant_id       varchar(20) not null,
    return_id       bigint not null,
    return_item_id  bigint not null,
    order_id        bigint not null,
    order_item_id   bigint not null,
    code_id         bigint not null,
    cycle_id        bigint not null,
    unique_value    varchar(64) not null,
    create_time     datetime null,
    unique key uk_src_cycle (cycle_id),
    key idx_src_return (tenant_id, return_id),
    key idx_src_code (code_id)
) engine=innodb default charset=utf8mb4 comment='退货单-具体溯源码';

create table qrcode_code_operation_log (
    id             bigint auto_increment primary key,
    tenant_id      varchar(20) not null,
    code_id        bigint not null,
    cycle_id       bigint null,
    action         varchar(32) not null,
    reason         varchar(500) not null,
    operator_id    bigint null,
    operator_name  varchar(64) null,
    create_time    datetime null,
    key idx_qcol_code (tenant_id, code_id, create_time)
) engine=innodb default charset=utf8mb4 comment='溯源码人工操作审计';
```

为 `qrcode_unique_code` 增加 `current_cycle_id`；为 `qrcode_payment_order`、`qrcode_claim_log`、`qrcode_add_intent`、`qrcode_scan_log` 增加可空 `cycle_id` 和对应普通索引。

- [ ] **Step 3: 回填基线周期**

每枚有销售码关联的码，只取最新一条 `sale_order_qrcode` 建立 `cycle_no=1`、`baseline_flag='1'` 的周期。状态规则：

```sql
case
  when c.status = '2' and c.return_flag = '1' then 'RETURNED'
  when c.status = '2' then 'CLAIMED'
  when c.status = '1' then 'REPORTED'
  else 'RETURNED'
end
```

`reward_outcome` 在 `status='2'` 时为 `SUCCESS`；`status='0' and return_flag='1'` 时为 `NONE`。订单、门店、商家、上报人、上报时间和退货单号优先取码主表当前字段，缺失的订单字段取最新关联销售单。回填后设置 `qrcode_unique_code.current_cycle_id`，并按码当前周期回填支付、领取、加微和扫码日志的 `cycle_id`。保留所有旧 `success_uk`，不重置任何码状态。

- [ ] **Step 4: 更新菜单**

将菜单 `9006` 的名称改为“售后中心”，路径改为 `aftersale`，组件改为 `fawrs/aftersale/index`，权限改为 `fawrs:afterSale:list`。新增 `900601`“售后导出”和 `900602`“售后处理”，分别使用 `fawrs:afterSale:export`、`fawrs:afterSale:handle`。菜单插入使用 `insert ... select ... where not exists`，并加入套餐 `900001`。导出按钮授予已有 `9006` 的角色；处理按钮只授予 `admin` 角色，自定义角色由企业自行勾选。

- [ ] **Step 5: 编译并检查迁移**

Run:

```bash
cd server && mvn -pl ruoyi-modules/fawrs-business -am -DskipTests compile
git diff --check -- server/script/sql/fawrs/V36__code_cycle_after_sales.sql deploy/qrcode-v36-preflight.sql
```

Expected: `BUILD SUCCESS`，`diff --check` 无输出。若有可用本地测试库，先在空库副本执行迁移并重复运行预检；不得在本步骤连接或修改 RDS。

---

### Task 2: 销售上报创建周期

**Files:**
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeCycleService.java`
- Create: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/qrcode/QrcodeCycleServiceTest.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeReportService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeCodeCycle.java`

**Interfaces:**
- Produces:

```java
QrcodeCodeCycle createForReport(QrcodeUniqueCode code, SaleOrder order,
                                SaleOrderItem item, SaleOrderQrcode link,
                                ClaimOwnerAssignment owner, LocalDateTime now);
QrcodeCodeCycle requireCurrent(QrcodeUniqueCode code);
```

- `createForReport` 在码行已锁定的前提下查询最大 `cycle_no`，插入下一周期，并更新 `code.current_cycle_id`。
- `requireCurrent` 在 `current_cycle_id` 为空或周期不存在时抛出 `ServiceException("溯源码销售周期不存在，请联系管理员核对")`，不把新支付挂到历史周期。

- [ ] **Step 1: 写失败测试**

测试构造 `codeId=88`、已有 `cycleNo=2` 的查询结果，调用 `createForReport` 后捕获插入实体，断言：

```java
assertEquals(3, cycle.getCycleNo());
assertEquals("REPORTED", cycle.getStatus());
assertEquals(701L, cycle.getOrderId());
assertEquals(901L, cycle.getOrderQrcodeId());
assertEquals(55L, cycle.getReportSalespersonId());
verify(codeMapper).update(null, currentCycleUpdateCaptor.capture());
```

另一个测试让 `currentCycleId=404` 且 mapper 返回 `null`，断言 `requireCurrent` 抛出包含“销售周期不存在”的异常。

- [ ] **Step 2: 运行并确认失败**

Run:

```bash
cd server && mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest=QrcodeCycleServiceTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: 编译失败，提示 `QrcodeCycleService` 不存在。

- [ ] **Step 3: 实现并接入上报**

在 `QrcodeReportService.flipToReported` 中，保持原有条件更新和码行锁不变；在 `orderQrcodeMapper.insert(link)` 成功后立即调用 `cycleService.createForReport(...)`。任何周期插入失败都随销售事务回滚，不能出现“码已上报但没有周期”的提交结果。

- [ ] **Step 4: 运行测试**

运行 Step 2 的同一命令。Expected: `Tests run: 2, Failures: 0, Errors: 0`。

---

### Task 3: 领奖支付与顾客状态按周期隔离

**Files:**
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeClaimOrderService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeCodeStatusResolver.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeCustomerPrizeService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeLandingService.java`
- Create: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/qrcode/QrcodeCodeStatusResolverTest.java`

**Interfaces:**
- Consumes: `QrcodeCycleService.requireCurrent(code)`。
- Produces: 新支付单和成功日志的 `cycleId`；新成功防重键 `cycle:{cycleId}`。
- 旧 `success_uk` 保持原值；只有新成功日志使用周期键。

- [ ] **Step 1: 写状态隔离失败测试**

构造 `code.currentCycleId=2002`、旧支付单 `cycleId=2001/status=SUCCESS`、当前码 `status=0/returnFlag=1`。调用 resolver 后断言不是 `CLAIMED`，而是 `RETURNED`。再构造当前周期支付 `2002/SUCCESS`，断言为 `CLAIMED`。

- [ ] **Step 2: 实现周期过滤**

`QrcodeCodeStatusResolver.resolve` 忽略与 `code.currentCycleId` 明确不一致的支付单；历史数据任一侧 `cycleId` 为空时保持兼容，不直接忽略。`QrcodeCustomerPrizeService` 的结果查询和“我的奖品”批量查询按当前 `cycleId` 选择支付单；`findInflightByCode` 增加当前周期条件。

`doCreateOrder` 在创建支付单前调用 `requireCurrent`，要求周期状态为 `REPORTED`，并把 `cycleId` 写入订单。`markSuccess` 在更新码为 `2` 的同一事务内把当前周期更新为 `CLAIMED/rewardOutcome=SUCCESS`。

将三处成功键生成统一为：

```java
private String successUk(QrcodePaymentOrder order) {
    return order.getCycleId() == null
        ? order.getUniqueValue()
        : "cycle:" + order.getCycleId();
}
```

`insertSuccessLog`、`baseLog`、`QrcodeLandingService.claimLog` 均写入当前 `cycleId`。失败日志继续使用随机 `F-...` 键。

- [ ] **Step 3: 运行定向测试**

Run:

```bash
cd server && mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest=QrcodeCodeStatusResolverTest,QrcodeCycleServiceTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: 全部通过。

---

### Task 4: 逐码退货选择与状态回滚

**Files:**
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/dto/SaleReturnBody.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/service/SaleReturnCodePlanner.java`
- Create: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/sales/SaleReturnCodePlannerTest.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeReturnService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/service/SaleReturnService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/controller/StoreSaleController.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/dto/SaleReturnScanBody.java`

**Interfaces:**

```java
public record CodeRef(Long orderItemId, Long codeId, Long cycleId, String uniqueValue) {}
public record Selection(Long orderItemId, Long codeId, Long cycleId, String uniqueValue) {}

public static List<Selection> plan(
    String type,
    List<SaleReturnBody.ItemInput> requested,
    List<CodeRef> orderCodes,
    Set<Long> codeManagedItemIds,
    boolean legacyOrder);
```

- `ItemInput` 新增 `List<String> traceCodes`。
- 新订单的有码明细：`traceCodes` 必填、不得重复，数量必须等于 `qty`，且每个码属于该明细和当前有效周期。
- 整单作废：选择该单全部当前有效周期；数量与剩余可退数量不一致时，新订单直接报错。
- `legacyOrder=true` 且历史数量与码无法一一对应时，允许返回空选择并走旧数量退货；不得对这种情况生成“精确领奖后退货”结论。

- [ ] **Step 1: 写 planner 失败测试**

至少覆盖以下断言：

```java
assertEquals(2, planner.plan("partial", List.of(req(11, 2, "C1", "C2")),
    codes(), Set.of(11L), false).size());

assertThrows(ServiceException.class, () -> planner.plan("partial",
    List.of(req(11, 2, "C1")), codes(), Set.of(11L), false));

assertThrows(ServiceException.class, () -> planner.plan("partial",
    List.of(req(11, 1, "C2")), codes(), Set.of(11L), false));

assertTrue(planner.plan("partial", List.of(req(11, 1)),
    codes(), Set.of(11L), true).isEmpty());
```

再覆盖重复码、跨明细码、整单作废和新订单缺少 `traceCodes`。

- [ ] **Step 2: 运行确认失败**

Run:

```bash
cd server && mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest=SaleReturnCodePlannerTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: 编译失败，提示 planner 不存在。

- [ ] **Step 3: 实现 planner**

按 `orderItemId` 建立候选码索引，先校验请求数量、重复值和归属，再返回选择结果。`void` 忽略请求中的码列表，但必须验证选择总数等于 `SaleReturnAssembler.ReturnPlan.totalQty()`。错误文案包含商品名或码值，便于门店定位。

- [ ] **Step 4: 实现退货事务**

`SaleReturnService.submitReturn` 在生成退货单前加载本单销售码和周期，计算 `legacyOrder`：本单周期全部为 `baseline_flag='1'` 时才为 `true`。先构造原退货计划，再调用 planner。

退货明细插入后，建立 `orderItemId -> returnItemId` 映射并调用 `QrcodeReturnService.apply(...)`。该方法对每个码执行 `selectById ... for update`，并再次检查：

1. 码、周期和原订单匹配，周期不是 `RETURNED`。
2. 当前周期没有 `PROCESSING/UNKNOWN` 支付，也没有 `claim_inflight_no`。
3. 有 `SUCCESS` 支付时 `reward_outcome=SUCCESS`；没有成功支付时为 `NONE` 或 `FAILED`。
4. 更新周期为 `RETURNED`，写入 `returnId/returnOrderNo/returnTime`。
5. 插入 `sale_return_code`，依赖唯一键防止重复退货。
6. 将码恢复为 `0`，清空当前上报/领奖快照和 `claim_inflight_no`，设置 `return_flag='1'`、退货时间和退货单号。

只有 `selections.isEmpty()` 且走历史兼容时，才调用旧 `qrcodeReportService.rollback(...)`。新订单不得进入旧 FIFO 分支。

- [ ] **Step 5: 增加门店退货验码接口**

新增 `POST /store-api/sale/return/scan`，请求包含 `orderId` 和 `content`。解析完整 URL 中的 `c/s` 并验签，允许直接传唯一码；校验订单属于当前门店、码属于该订单且周期可退，返回码值、`codeId`、`cycleId`、`orderItemId`、商品名、颜色和尺码。该接口只校验，不改变状态。

- [ ] **Step 6: 运行销售与退货测试**

Run:

```bash
cd server && mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest=SaleReturnCodePlannerTest,SaleReturnAssemblerTest,QrcodeCycleServiceTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: 全部通过。

---

### Task 5: 售后查询、详情与历史异常码重新激活

**Files:**
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/dto/AfterSaleQuery.java`、`server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/dto/AfterSaleOrderView.java`、`server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/dto/AfterSaleCodeView.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/service/AfterSaleQueryService.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/controller/AfterSaleController.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/service/SaleService.java`（订单详情增加 `qrcodes`）
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/service/SaleReturnService.java`（复用详情数据）

**Interfaces:**
- `GET /fawrs/after-sale/list`：分页退货单，参数 `returnNo/orderNo/codeValue/storeId/merchantId/staffId/rewardOutcome/startDate/endDate`。
- `GET /fawrs/after-sale/{returnId}`：退货单、退货明细、码周期、支付单和操作日志。
- `GET /fawrs/after-sale/export`：按当前筛选导出码级扁平记录。
- `POST /fawrs/after-sale/reactivate`：`{codeId, reason}`，权限 `fawrs:afterSale:handle`。

- [ ] **Step 1: 实现查询**

以 `sale_return_order` 为分页主表，沿用 `UserScopeService.applyStoreQuery` 或 `storeScopeSql` 的同一套商家/门店范围。传入码值、店员或奖励结果筛选时，先从 `sale_return_code` / `qrcode_code_cycle` 查出 `returnId` 集合，再添加 `id in (...)`；空集合直接返回空页，不能退化为无筛选。

每个退货单批量加载 `sale_return_code`，再批量加载周期、支付单和码信息。没有码明细的历史退货生成一行 `legacyQuantity=true` 的汇总视图，不伪造具体码或奖励结果。

- [ ] **Step 2: 实现人工重新激活**

仅允许对 `status='2' and return_flag='1'` 的历史已领奖退货码操作。锁定码并检查当前周期没有处理中/未知支付；成功支付记录保留。操作后将码置为 `0`、清空当前领奖快照、保留 `return_flag='1'`，并写入 `qrcode_code_operation_log`，动作 `MANUAL_REACTIVATE`，原因长度 5–500。已经是 `0` 的码返回“当前无需重新激活”，不重复写日志。

- [ ] **Step 3: 订单详情返回可退码**

`SaleService.detail` 增加 `qrcodes`：每条包含 `linkId/orderItemId/codeId/uniqueValue/cycleId/cycleStatus/rewardOutcome/returned`。门店端据此判断商品行是逐码退货还是历史数量退货。

- [ ] **Step 4: 编译与定向测试**

Run:

```bash
cd server && mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest=SaleReturnCodePlannerTest,SaleReturnAssemblerTest test
```

Expected: `BUILD SUCCESS`。为查询空集合和数据范围补充 Mockito 测试：筛选命中 0 个 `returnId` 时不得调用无 `in` 条件的分页查询。

---

### Task 6: 管理端售后中心

**Files:**
- Create: `admin/src/api/fawrs/afterSale.ts`
- Create: `admin/src/views/fawrs/aftersale/index.vue`
- Create: `admin/src/views/fawrs/aftersale/afterSaleUtils.ts`
- Create: `admin/src/views/fawrs/aftersale/afterSaleUtils.test.ts`

**Interfaces:**
- `listAfterSale(query)`、`getAfterSale(id)`、`exportAfterSale(query)`、`reactivateCode(data)`。
- `afterSaleUtils` 提供 `rewardText(outcome)`、`cycleStatusText(status)`、`buildAfterSaleQuery(form)`；空字符串、`null` 和 `undefined` 不进入请求参数。

- [ ] **Step 1: 写工具函数失败测试**

```ts
expect(buildAfterSaleQuery({ returnNo: 'R1', codeValue: '', staffId: null }))
  .toEqual({ returnNo: 'R1' });
expect(rewardText('SUCCESS')).toBe('已付款');
expect(cycleStatusText('RETURNED')).toBe('已退货');
```

Run: `cd admin && npx vitest run src/views/fawrs/aftersale/afterSaleUtils.test.ts`。Expected: 失败，提示模块不存在。

- [ ] **Step 2: 实现 API、工具和页面**

页面包含筛选栏、退货单表格和展开行：

- 主行：退货单号、原订单、商家/门店、退货类型、件数、状态、时间。
- 展开行：溯源码、商品 SKU、上报店员、周期号、奖励结果、支付单号、退货时间。
- 操作：查看时间线、导出；有 `fawrs:afterSale:handle` 时显示“历史码重新激活”。
- 时间线弹窗展示销售、支付、退货和人工操作；历史无码记录明确显示“数量退货，无具体溯源码”。
- 导出调用现有 `download` 工具，不直接拼接带 token 的 URL。

- [ ] **Step 3: 运行前端测试和构建**

```bash
cd admin && npx vitest run src/views/fawrs/aftersale/afterSaleUtils.test.ts
cd admin && npm run build:prod
```

Expected: 测试通过，生产构建成功。项目既有 `vue-tsc` 历史错误不作为本任务通过依据；不得新增本文件相关诊断。

---

### Task 7: 门店端逐码退货交互

**Files:**
- Modify: `app/src/api/sale.ts`
- Modify: `app/src/api/types.ts`
- Modify: `app/src/pages/sale/detail.vue`

**Interfaces:**
- `scanReturnCode(orderId, content): Promise<ReturnCodeResolve>`。
- `ReturnItemInput` 增加可选 `traceCodes: string[]`。
- `SaleDetail.qrcodes` 使用 Task 5 返回结构。

- [ ] **Step 1: 扩展 API 类型**

保持 `submitReturn` 现有参数兼容；当某个明细为码管理时，在对应 item 中传 `traceCodes`。`void` 不传 `traceCodes`，由服务端整单选择。

- [ ] **Step 2: 修改退货页面**

- 部分退货选择商品后，如果该商品有溯源码，隐藏数量步进器，显示“扫码添加退货码”和已添加码列表。
- 每扫一枚调用 `return/scan`；成功后加入该商品的 `traceCodes`，重复码即时提示且不加入。
- 已添加数量等于原退货数量时才允许提交；提交前再次由服务端校验。
- 历史无码商品继续显示原数量步进器。
- 整单作废显示“系统将处理本单全部可退溯源码”，不要求逐枚扫描。
- 扫码失败、支付处理中和码不属于本单时展示后端原文，不本地吞掉异常。

- [ ] **Step 3: 构建 H5 和微信小程序**

```bash
cd app && npm run build:h5
cd app && npm run build:mp-weixin
```

Expected: 两个构建均成功。微信开发者工具中至少完成一次页面编译检查；没有真实测试订单时不构造或修改正式租户数据。

---

### Task 8: 全量回归与部署说明

**Files:**
- Modify: `docs/DATA-DICTIONARY.md`（仅追加周期、退货码和操作日志说明）
- Modify: `docs/API.md`（仅追加本计划新增接口）

- [ ] **Step 1: 运行后端相关测试**

```bash
cd server && mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest='SaleReturn*Test,QrcodeCycleServiceTest,QrcodeCodeStatusResolverTest' \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: 无失败、无错误。

- [ ] **Step 2: 运行前端验证**

```bash
cd admin && npx vitest run
cd admin && npm run build:prod
cd app && npm run build:h5
```

Expected: 全部通过。若全量 Vitest 含与本次无关的既有失败，必须记录具体失败用例并证明本次相关测试通过，不能声称全量通过。

- [ ] **Step 3: 手工验收清单**

在非生产测试企业准备两枚测试码：

1. 销售上报 C1，顾客未领奖，部分退货扫描 C1；确认码恢复未上报，售后中心可见，再次上报生成周期 2。
2. 模拟 C2 支付成功后退货；确认旧支付记录保留、码恢复未上报、售后显示 `SUCCESS`，再次上报生成周期 2，旧顾客记录不覆盖新周期。
3. 构造重复退货、重复码、跨订单码和处理中支付，确认均被拒绝且事务回滚。
4. 历史无码订单仍能按数量退货，并明确标记为非精确码级售后。
5. 商家/门店账号只能看到自身数据，无 `fawrs:afterSale:handle` 的账号看不到重新激活操作。

- [ ] **Step 4: 编写部署顺序**

交付说明必须写明：先执行 `qrcode-v36-preflight.sql`，再执行 V36；先备份结构和相关表，再部署后端和 admin；门店 H5/小程序发布前保持旧客户端对无码历史订单的兼容。不得在未确认时执行历史码批量重新激活，也不得切换真实支付凭证。

---

## Self-Review 结果

- 规格中的周期、逐码退货、支付隔离、历史兼容、售后查询、数据权限和门店/管理端均有对应任务。
- 风险阈值、佣金、定位和商城补报不属于阶段 A，不在本计划中提前实现。
- `cycleId`、`cycleNo`、`traceCodes`、`CodeRef`、`Selection` 在任务间使用同一名称。
- 不包含自动提交、推送或生产数据修改步骤。
