# 一物一码溯源、上报、打印与红包闭环 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 交付“企业按 SKU 发码、厂家打印吊牌标签、店员扫溯源码上报、顾客加企微领红包、后台追踪与对账”的完整可运营闭环。

**Architecture:** 保留现有 RuoYi-Vue-Plus 多租户骨架和活码状态机，在 `fawrs-business` 内逐步增加 SKU 关联、全局发号、标签打印、运营查询和支付发放单。远程企微/红包调用与本地数据库事务分离，使用原商户单号幂等查询推进未知结果。

**Tech Stack:** Java 17、Spring Boot 3、MyBatis-Plus、MySQL 5.7、Redis、JUnit 5、MockMvc、Vue 3、TypeScript、Element Plus、uni-app、ZXing、Hutool HTTP/JSON。

## Global Constraints

- 溯源码全平台全局唯一；数据库全局唯一索引必须存在，不能只依赖应用层判断。
- 厂家条码和厂家唯一码只用于识别商品，不与溯源码一一绑定。
- 新溯源码必须关联有效 `product_id + sku_id`；历史无 SKU 码只兼容查询和旧上报。
- 真实销售由门店 ERP/POS 开立；本系统只生成“销售上报单”，不回写 POS。
- 扫码本身不改状态；提交上报才把 `0` 翻为 `1`；明确红包成功后才把 `1` 翻为 `2`。
- 不做 A4、多列标签；只做单列标签纸，默认 `40 × 30 mm`，尺寸可配置。
- 租户级企微和支付凭证归企业所有；平台凭证不得替代企业出资。
- 生产选择 `wework` 后禁止静默降级 Mock；只有显式 `provider=mock` 才能模拟发放。
- MySQL 5.7 兼容，不使用 CTE、窗口函数、函数索引或 `ADD COLUMN IF NOT EXISTS`。
- 不修改或回滚工作区现有 V26 商品导入、其未提交测试以及 `app/vite.config.ts` 的 H5 `base="/h5/"`。
- 文件修改使用 `apply_patch`；Maven 测试必须显式带 `-DskipTests=false`。
- 不执行 `git commit`、`git push` 或创建分支，除非用户另行明确要求；每个任务结束用 `git diff --check` 和 `git status --short` 检查。

## Stage Map

1. **阶段一（Task 1–6）**：SKU 发码、全局溯源号、扫码上报和单列标签打印。
2. **阶段二（Task 7–9）**：溯源码、扫码记录和领取记录的后台查询、详情与导出。
3. **阶段三（Task 10–16）**：企微加微绑定、签名领取票据、真实红包、状态查询和对账。

每个阶段结束都必须保持可编译、可测试、可独立部署；阶段三开始前不删除现有 Mock 演示能力。

## File Map

### 阶段一

- `server/script/sql/fawrs/V27__fawrs_trace_sku_print.sql`：全局发号、批次 SKU 明细、码关联和打印模板。
- `qrcode/domain/QrcodeTraceSequence.java`、`QrcodeBatchItem.java`、`QrcodePrintTemplate.java`：新增持久化模型。
- `qrcode/mapper/QrcodeTraceSequenceMapper.java`：跨租户全局取号。
- `qrcode/service/QrcodeSkuService.java`：SKU 选项、发码快照和主识别码解析。
- `qrcode/service/QrcodeGenerateService.java`：按 SKU 数量生成批次和溯源码。
- `qrcode/service/QrcodePrintService.java`：标签模板校验和自包含打印 HTML。
- `qrcode/controller/QrcodePrintController.java`：模板 CRUD 与打印页输出。
- `masterdata/service/ProductService.java`、`sales/service/SaleAssembler.java`、`sales/service/SaleService.java`：按 SKU 上报。
- `qrcode/service/QrcodeScanService.java`、`QrcodeReportService.java`：溯源码查 SKU、SKU 一致性和商家范围校验。
- `platform/TenantDefaultRoleService.java`：新开户企业的运营角色默认获得发码/打印权限。
- `app/src/pages/sale/scan.vue`、`app/src/api/sale.ts`、`app/src/api/types.ts`：主流程改为扫溯源码。
- `admin/src/api/fawrs/qrcode.ts`、`admin/src/views/fawrs/qrcode/index.vue`：SKU 选码、生成和打印入口。

### 阶段二

- `server/script/sql/fawrs/V28__fawrs_qrcode_record_index.sql`：运营查询索引和导出权限。
- `qrcode/dto/QrcodeCodeView.java`、`QrcodeCodeDetailView.java`、`QrcodeClaimLogView.java`：运营查询模型。
- `qrcode/dto/QrcodeCodeQuery.java`、`QrcodeScanQuery.java`、`QrcodeClaimQuery.java`、`QrcodeScanLogView.java`：查询条件和扫码记录模型。
- `qrcode/service/QrcodeRecordService.java`：码、扫码和发放记录查询/导出数据装配。
- `qrcode/controller/QrcodeRecordController.java`：只读记录 API。
- `qrcode/dto/QrcodeCodeExportRow.java`、`QrcodeScanExportRow.java`、`QrcodeClaimExportRow.java`：Excel 导出行。
- `admin/src/views/fawrs/qrcode/components/CodeRecordTab.vue`、`ScanRecordTab.vue`、`ClaimRecordTab.vue`：记录页签。
- `admin/src/api/fawrs/qrcodeRecord.ts`：记录查询、详情和导出 API。

### 阶段三

- `V29__fawrs_wework_redpack_order.sql`：加微意图、支付凭证字段、发放单和资金锁。
- `qrcode/domain/QrcodeAddIntent.java`、`QrcodePaymentOrder.java`、`QrcodeClaimTicket.java`：加微意图、发放单和无状态领取票据。
- `qrcode/mapper/QrcodeAddIntentMapper.java`、`QrcodePaymentOrderMapper.java`：意图与发放单持久化。
- `qrcode/service/QrcodeContactWayService.java`：按码创建临时联系我渠道。
- `qrcode/service/QrcodeClaimTicketService.java`：HMAC 领取票据签发与校验。
- `qrcode/service/QrcodeClaimOrderService.java`：预算冻结、发放单和码状态的本地事务。
- `qrcode/service/QrcodePaymentService.java`：远程调用编排，不在数据库事务内付款。
- `qrcode/controller/QrcodePaymentController.java`、`qrcode/dto/QrcodePaymentQuery.java`、`QrcodePaymentView.java`、`QrcodePaymentExportRow.java`：支付单查询、同步和导出。
- `qrcode/gateway/WeworkRedpackGateway.java`、`WeworkPaySigner.java`、`WeworkMerchantTls.java`：真实企微红包。
- `qrcode/service/QrcodePaymentReconciliationJob.java`：发放中/未知单查询推进。
- `admin/src/views/fawrs/qrcode/components/PaymentRecordTab.vue`、`admin/src/views/fawrs/wework/config.vue`：发放单运营界面和完整支付凭证配置。

---

## Task 1: V27 数据结构与全局发号表

**Files:**
- Create: `server/script/sql/fawrs/V27__fawrs_trace_sku_print.sql`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeUniqueCode.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeBatch.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeBatchItem.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodePrintTemplate.java`
- Modify: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeSchemaIntegrationTest.java`

**Interfaces:**
- Produces: `QrcodeUniqueCode.productId/skuId/batchItemId`。
- Produces: `QrcodeBatch.generateMode/totalQuantity`。
- Produces: `QrcodeBatchItem` 与 `QrcodePrintTemplate` 的字段和 Lombok getter/setter。

- [ ] **Step 1: 验证现有 V26 商品导入基线**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=ProductImportIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: `ProductImportIntegrationTest` 全部通过。若失败，只修复 V26 商品导入本身的问题，不回滚其功能或测试。

- [ ] **Step 2: 写迁移和结构断言测试**

在 `QrcodeSchemaIntegrationTest` 增加测试，通过 `JdbcTemplate` 查询 `information_schema.columns`：

```java
@Test
void v27TraceSkuAndPrintSchemaExists() {
    Integer skuColumns = jdbcTemplate.queryForObject(
        "select count(*) from information_schema.columns " +
        "where table_schema = database() and table_name = 'qrcode_unique_code' " +
        "and column_name in ('product_id','sku_id','batch_item_id')", Integer.class);
    assertEquals(3, skuColumns);
    Integer indexes = jdbcTemplate.queryForObject(
        "select count(*) from information_schema.statistics " +
        "where table_schema = database() and table_name = 'qrcode_unique_code' " +
        "and index_name = 'uk_quc_value' and non_unique = 0", Integer.class);
    assertEquals(1, indexes);
}
```

- [ ] **Step 3: 编写 MySQL 5.7 迁移**

迁移按以下结构实现，索引名、列名必须与实体一致：

```sql
create table qrcode_trace_sequence (
    id            tinyint      not null primary key,
    current_value bigint       not null default 0,
    update_time   datetime     null
) engine = innodb comment = '全平台溯源码发号序列';

insert into qrcode_trace_sequence(id, current_value, update_time) values (1, 0, now());

alter table qrcode_unique_code
    add column product_id    bigint null comment '商品id（新码必填）' after barcode,
    add column sku_id        bigint null comment 'SKU id（新码必填）' after product_id,
    add column batch_item_id bigint null comment '批次SKU行id' after sku_id,
    add key idx_quc_sku_status (tenant_id, sku_id, status),
    add key idx_quc_batch_item (batch_item_id);

alter table qrcode_batch
    add column generate_mode  varchar(10) not null default 'excel' comment '生成方式（excel/sku）' after source_file,
    add column total_quantity int not null default 0 comment '生成溯源码总数量' after total_rows;

create table qrcode_batch_item (
    id               bigint       auto_increment primary key,
    tenant_id        varchar(20)  not null,
    batch_id         bigint       not null,
    activity_id      bigint       not null,
    product_id       bigint       not null,
    sku_id           bigint       not null,
    barcode_snapshot varchar(64)  not null,
    product_snapshot json         not null,
    quantity         int          not null,
    seq_len          int          not null,
    seq_start        bigint       not null,
    seq_end          bigint       not null,
    create_time      datetime     null,
    key idx_qbi_batch (batch_id),
    key idx_qbi_sku (tenant_id, sku_id)
) engine = innodb comment = '批次SKU发码明细与商品快照';

create table qrcode_print_template (
    id             bigint       auto_increment primary key,
    tenant_id      varchar(20)  not null,
    name           varchar(100) not null,
    width_mm       decimal(6,2) not null default 40.00,
    height_mm      decimal(6,2) not null default 30.00,
    margin_mm      decimal(5,2) not null default 2.00,
    qr_size_mm     decimal(6,2) not null default 18.00,
    layout         varchar(20)  not null default 'qr_left',
    font_size_pt   decimal(4,1) not null default 7.0,
    show_fields    varchar(500) not null,
    footer_text    varchar(200) null,
    is_default     char(1)      not null default '0',
    create_by      bigint       null,
    create_time    datetime     null,
    update_by      bigint       null,
    update_time    datetime     null,
    key idx_qpt_tenant (tenant_id)
) engine = innodb comment = '企业单列溯源标签模板';
```

`product_snapshot` 保存品牌、货号、品名、颜色、尺码、主识别码和吊牌价。

- [ ] **Step 4: 应用 V27 到测试库**

```bash
MYSQL_PWD=133301 /usr/local/mysql/bin/mysql -h127.0.0.1 -uroot \
  fawrs_test < server/script/sql/fawrs/V27__fawrs_trace_sku_print.sql
```

Expected: 迁移成功。此时新实体尚不存在，测试编译失败属于预期红灯。

- [ ] **Step 5: 增加实体并运行结构测试**

实体使用 `@TableName`、`@TableId(type = IdType.AUTO)` 和 Lombok `@Data`。`QrcodePrintTemplate.showFields` 保存 JSON 数组字符串，例如 `["productCode","colorName","sizeName","traceCode"]`。

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=QrcodeSchemaIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: `QrcodeSchemaIntegrationTest` 全部通过。

- [ ] **Step 6: 检查工作区**

```bash
git diff --check
git status --short
```

Expected: 只出现本任务文件和原有未提交的 V26/商品导入改动；没有空白错误，没有回滚 `app/vite.config.ts`。

---

## Task 2: 全局发号与按 SKU 生成批次

**Files:**
- Create: `qrcode/mapper/QrcodeTraceSequenceMapper.java`
- Create: `qrcode/dto/QrcodeGenerateBody.java`
- Create: `qrcode/service/QrcodeSkuService.java`
- Create: `qrcode/service/QrcodeGenerateService.java`
- Modify: `qrcode/service/QrcodeImportService.java`
- Modify: `qrcode/controller/QrcodeController.java`
- Modify: `platform/TenantDefaultRoleService.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeTraceGenerationIntegrationTest.java`

**Interfaces:**
- Produces: `QrcodeSkuService.SkuSnapshot requireSku(Long skuId)`，record 字段为 `productId/skuId/barcode/brand/productCode/productName/colorName/sizeName/retailPrice`。
- Produces: `QrcodeGenerateService.generate(Long tenantId, Long operatorId, QrcodeGenerateBody body, String sourceFile)` 返回 `QrcodeBatch`。
- Produces: `POST /fawrs/qrcode/batch/generate`，返回 `R<Long>`，data 为批次 ID。
- Produces: `GET /fawrs/qrcode/sku/options?keyword=&pageNum=&pageSize=`，返回当前租户有效 SKU 分页。

- [ ] **Step 1: 写跨企业全局唯一测试**

```java
@Test
void generatesGloballyUniqueTraceCodesAcrossTenants() throws Exception {
    Long batchA = generateAs("100001", skuA, 5, 4);
    Long batchB = generateAs("100002", skuB, 3, 4);
    List<String> codesA = traceCodesOf(batchA);
    List<String> codesB = traceCodesOf(batchB);
    assertEquals(5, codesA.size());
    assertEquals(3, codesB.size());
    assertTrue(codesA.stream().noneMatch(codesB::contains));
    assertEquals(8, jdbcTemplate.queryForObject(
        "select count(distinct unique_value) from qrcode_unique_code where batch_id in (?,?)",
        Integer.class, batchA, batchB));
}
```

另写 `newGenerationDoesNotContainBarcode()`：厂家条码 `690000000001` 生成的溯源码不得以该条码开头，且 `skuId` 等于所选 SKU。

继续增加两个测试：`sequenceExpandsBeyondConfiguredWidth` 将全局序列置为 9998 后，以 `seqLen=4` 生成 2 枚码，断言得到 `SY9999`、`SY10000`；`concurrentGenerationsNeverReuseSequence` 使用至少 4 个线程跨两个租户并发生成，断言所有码值和 `seq_num` 均无重复。并发测试必须调用真实数据库事务和全局发号器，不能用单线程循环替代。

- [ ] **Step 2: 运行测试确认失败**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=QrcodeTraceGenerationIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: 编译失败，提示 `QrcodeGenerateService` 或 `QrcodeGenerateBody` 不存在。

- [ ] **Step 3: 实现全局取号 Mapper**

```java
@Mapper
@InterceptorIgnore(tenantLine = "true")
public interface QrcodeTraceSequenceMapper {
    @Update("update qrcode_trace_sequence set current_value = last_insert_id(current_value + #{count}), update_time = now() where id = 1")
    int allocate(@Param("count") long count);

    @Select("select last_insert_id()")
    Long lastAllocatedEnd();
}
```

`allocate` 与 `lastAllocatedEnd` 必须在同一个事务、同一个数据库连接中调用。`QrcodeGenerateService` 使用 `@Transactional(rollbackFor = Exception.class)`。

- [ ] **Step 4: 实现 SKU 快照和生成逻辑**

`QrcodeSkuService.requireSku` 通过 `ProductSkuMapper`、`ProductMapper` 和 `SkuBarcodeMapper` 校验 SKU、商品属于当前租户且状态为 `0`。至少存在一个识别码；优先取 `is_primary='1'`，否则取按 ID 排序的第一条。不得根据溯源码反推或拼接厂家条码。

生成逻辑：

```java
long end = sequenceMapper.allocate(totalQuantity);
long cursor = end - totalQuantity + 1;
for (QrcodeGenerateBody.Item item : body.getItems()) {
    long itemStart = cursor;
    long itemEnd = cursor + item.getQuantity() - 1;
    QrcodeBatchItem batchItem = insertBatchItem(item, itemStart, itemEnd);
    for (long seq = itemStart; seq <= itemEnd; seq++) {
        String traceCode = "SY" + formatSeq(seq, item.getSeqLen());
        insertCode(activity, batch, batchItem, snapshot, traceCode, seq, item.getSeqLen());
    }
    cursor = itemEnd + 1;
}
```

每项数量 `1..100000`，`seqLen` 为 `1..20`，单次请求总数量不超过 `200000`。活动已结束时拒绝生成。`formatSeq` 复用现有补零逻辑，超过指定位数自然扩位。

- [ ] **Step 5: 改造旧 Excel 发码**

`QrcodeImportService` 保留“条码/数量/序号长度/批次号名称”四列。逐行通过 `QrcodeSkuService.requireByBarcode(barcode)` 找 SKU；找不到时该行失败，原因写“条码未匹配到已导入商品 SKU”。合法行同样走全局发号器，不再执行 `max(seq_num)` 或 `barcode + seq`。历史直接插入且 `sku_id` 为空的测试码继续兼容，不强制回填。

- [ ] **Step 6: 开放接口并配置权限**

`QrcodeController` 类上保留 `@SaCheckPermission("fawrs:qrcode:list")`，生成方法增加：

```java
@PostMapping("/batch/generate")
@SaCheckPermission("fawrs:qrcode:edit")
public R<Long> generateBatch(@RequestBody QrcodeGenerateBody body) {
    return R.ok(generateService.generate(LoginHelper.getTenantId(), LoginHelper.getUserId(), body, null).getId());
}
```

V27 增加按钮菜单 `901301`，权限为 `fawrs:qrcode:edit`，授予已有 `admin/ops` 角色；只读 `demo` 角色不授予。套餐包含 `9013` 时同步补上 `901301`。同时把 `901301` 加入 `TenantDefaultRoleService` 的 `ops` 菜单列表；企业管理员角色由开户逻辑获得全部企业菜单，不依赖该默认角色列表。

- [ ] **Step 7: 运行生成和旧导入测试**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=QrcodeTraceGenerationIntegrationTest,QrcodeImportIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: 新测试与旧 Excel 导入测试全部通过。

---

## Task 3: 小程序只凭溯源码定位 SKU 并上报

**Files:**
- Modify: `masterdata/service/ProductService.java`
- Modify: `sales/dto/SaleSubmitBody.java`
- Modify: `sales/service/SaleAssembler.java`
- Modify: `sales/service/SaleService.java`
- Modify: `qrcode/service/QrcodeScanService.java`
- Modify: `qrcode/service/QrcodeReportService.java`
- Modify: `app/src/api/sale.ts`
- Modify: `app/src/api/types.ts`
- Modify: `app/src/pages/sale/scan.vue`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeReportIntegrationTest.java`

**Interfaces:**
- Produces: `ProductService.findBySkuId(Long skuId)`，返回与 `findByBarcode` 相同结构，包含 `product/sku/barcode`。
- Produces: `SaleSubmitBody.ItemInput.skuId` 与 `traceCodes`；旧字段 `uniqueValues` 保留并作为兼容别名。
- Produces: 扫码响应 `qrcode.traceCode`，同时返回 `qrcode.uniqueValue` 供旧版小程序兼容。

- [ ] **Step 1: 写 SKU 权威校验测试**

```java
@Test
void traceCodeResolvesSkuWithoutMatchingManufacturerBarcode() throws Exception {
    Long skuId = seedProductAndSku(BARCODE1);
    QrcodeUniqueCode code = seedGeneratedTraceCode(skuId, BARCODE1, "SY0001");

    String scan = storeScan(qrUrl("SY0001", signOf("SY0001")));
    assertEquals(skuId, readJson(scan).at("/data/sku/id").asLong());
    assertEquals("SY0001", readJson(scan).at("/data/qrcode/traceCode").asText());

    String submit = submitTrace("SY0001", skuId, BARCODE1);
    assertEquals(200, readJson(submit).get("code").asInt(), submit);
    assertEquals(QrcodeUniqueCode.STATUS_REPORTED, codeOf("SY0001").getStatus());
}
```

另写 `rejectTraceCodeFromAnotherSku`：提交明细 `skuId` 与码的 `sku_id` 不同，期望业务错误且码仍为 `0`，不产生上报单。

- [ ] **Step 2: 运行测试并确认失败**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=QrcodeReportIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: 新测试在 `skuId` 字段或 SKU 比较处失败。

- [ ] **Step 3: 调整装配与商品解析**

`ItemInput` 放宽为 `barcode` 与 `skuId` 至少一个非空；`traceCodes` 与 `uniqueValues` 均保留。`SaleAssembler.mergeItems` 的分组键改为：

```java
String key = item.getSkuId() != null ? "SKU:" + item.getSkuId() : "BC:" + barcode;
```

合并首行时复制 `skuId`、`traceCodes`、`uniqueValues` 和 OCR 草稿字段。`SaleService` 对 `skuId != null` 的行调用 `findBySkuId`，否则继续走原条码、ERP 和 OCR 建档逻辑。

- [ ] **Step 4: 调整扫码与提交绑定**

`QrcodeScanService.productSnapshot` 对 `code.skuId != null` 的新码调用 `findBySkuId`；只有历史码走 `findByBarcode(code.barcode)`。响应同时写入 `traceCode` 和 `uniqueValue`。

`QrcodeReportService` 按 `skuId` 建立溯源码列表；旧客户端没有 `skuId` 时才按 barcode 匹配。数量必须等于明细数量，重复值在状态翻转前拒绝。`flipToReported` 对新码比较 `code.skuId` 与 `orderItem.skuId`；仅当 `code.skuId == null` 时退回比较 `code.barcode`。

提交前校验活动商家范围：`merchantScope` 为空表示全部；非空时必须包含当前订单 `merchantId`。领奖时间窗不影响销售上报。若码存在 `claim_inflight_no`，退货回滚跳过该码并报“奖品发放处理中，暂不能撤销上报”；`2 已领奖` 不回滚。

- [ ] **Step 5: 调整小程序主流程**

`ScanItem` 增加 `skuId`，将 `uniqueValues` 的显示文案改为“溯源码”。扫到 `qrcode.traceCode` 后按 `skuId` 合并同 SKU 商品；每件溯源码加入 `traceCodes`，数量固定为码数量。提交体发送 `skuId`、`barcode`、`qty`、`traceCodes`，同时发送与 `traceCodes` 相同的 `uniqueValues` 兼容旧后端。页面主按钮为“扫溯源码报销售”，原手动条码输入放入“无码补报”折叠区域。

- [ ] **Step 6: 运行后端测试和小程序类型检查**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=QrcodeReportIntegrationTest,QrcodeClaimIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false

export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
cd app && npm run type-check
```

Expected: 后端上报和领奖旧测试通过，`vue-tsc` 无新增类型错误。

---

## Task 4: 单列标签模板与批量打印 HTML

**Files:**
- Create: `qrcode/service/QrcodePrintService.java`
- Create: `qrcode/controller/QrcodePrintController.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodePrintIntegrationTest.java`
- Modify: `docs/API.md`

**Interfaces:**
- Produces: `GET /fawrs/qrcode/print-template/list`、`POST /fawrs/qrcode/print-template`、`PUT /fawrs/qrcode/print-template/{id}`、`DELETE /fawrs/qrcode/print-template/{id}`。
- Produces: `GET /fawrs/qrcode/batch/{batchId}/print.html?templateId={id}&skuId={id}&seqStart={n}&seqEnd={n}`，返回 `text/html;charset=UTF-8`。
- Produces: `QrcodePrintService.renderHtml(Long batchId, Long templateId, Long skuId, Long seqStart, Long seqEnd)`。

- [ ] **Step 1: 写模板校验和打印内容测试**

```java
@Test
void printHtmlContainsOneLabelPerCodeAndSkuSnapshot() throws Exception {
    long templateId = createTemplate(40, 30, "qr_left",
        List.of("productCode", "colorName", "sizeName", "traceCode"));
    MvcResult result = mockMvc.perform(get("/fawrs/qrcode/batch/" + batchId + "/print.html")
            .header("clientid", CLIENT_ID)
            .header("Authorization", "Bearer " + adminToken)
            .param("templateId", String.valueOf(templateId)))
        .andExpect(status().isOk()).andReturn();
    String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    assertEquals(2, countOccurrences(html, "class=\"label\""));
    assertTrue(html.contains("货号A"));
    assertTrue(html.contains("红色"));
    assertTrue(html.contains("SY0001"));
    assertTrue(html.contains("@page"));
    assertTrue(html.contains("size: 40mm 30mm"));
}
```

另测：非本租户模板 ID 返回 404；宽高不在 `15..100 mm`、二维码大于可打印区域时返回明确错误；范围超过 2000 枚时拒绝并提示缩小范围。

- [ ] **Step 2: 运行测试确认失败**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=QrcodePrintIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: 接口返回 404，测试失败。

- [ ] **Step 3: 实现模板 CRUD**

| 方法 | 路径 | 权限 |
|---|---|---|
| GET | `/fawrs/qrcode/print-template/list` | `fawrs:qrcode:list` |
| POST | `/fawrs/qrcode/print-template` | `fawrs:qrcode:edit` |
| PUT | `/fawrs/qrcode/print-template/{id}` | `fawrs:qrcode:edit` |
| DELETE | `/fawrs/qrcode/print-template/{id}` | `fawrs:qrcode:edit` |

保存时强制 `tenantId=LoginHelper.getTenantId()`；设为默认模板时，在同一事务内先清除该租户其他默认值。删除默认模板后不自动指定新默认值。

- [ ] **Step 4: 生成自包含打印 HTML**

每枚码使用 ZXing 生成 240×240 PNG，再 Base64 内嵌，避免打印页依赖鉴权图片请求。商品文字优先读取 `qrcode_batch_item.product_snapshot`，历史码没有快照时实时查 SKU；两者都没有的历史码拒绝打印并列出溯源码。

打印 CSS 必须包含：

```css
@page { size: 40mm 30mm; margin: 0; }
html, body { margin: 0; padding: 0; }
.label {
  box-sizing: border-box;
  width: 40mm;
  height: 30mm;
  padding: 2mm;
  overflow: hidden;
  page-break-after: always;
  break-after: page;
}
.label:last-child { page-break-after: auto; break-after: auto; }
```

实际宽高和边距从模板写入。`qr_left` 使用横向 flex，`qr_top` 使用纵向 flex；所有文本做 HTML 转义，防止商品资料中的脚本进入打印页。

- [ ] **Step 5: 运行打印测试**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=QrcodePrintIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: 模板、租户隔离、范围限制和 HTML 内容断言全部通过。

---

## Task 5: Admin 按 SKU 发码与模板打印界面

**Files:**
- Modify: `admin/src/api/fawrs/qrcode.ts`
- Modify: `admin/src/views/fawrs/qrcode/index.vue`
- Create: `admin/src/views/fawrs/qrcode/components/GenerateCodeDialog.vue`
- Create: `admin/src/views/fawrs/qrcode/components/PrintTemplateDialog.vue`
- Create: `admin/src/views/fawrs/qrcode/components/PrintDialog.vue`

**Interfaces:**
- Consumes: Task 2 的 `/sku/options`、`/batch/generate`。
- Consumes: Task 4 的模板 CRUD 与 `print.html`。
- Produces: 批次行操作“打印标签”和“打印模板”。

- [ ] **Step 1: 扩展 API 类型**

```ts
export interface GenerateCodeItem {
  skuId: number;
  quantity: number;
  seqLen: number;
}

export function generateQrcodeBatch(data: {
  activityId: number;
  batchName: string;
  items: GenerateCodeItem[];
}): AxiosPromise<number> {
  return request({ url: '/fawrs/qrcode/batch/generate', method: 'post', data });
}
```

同时增加 `pageQrcodeSku`、`listPrintTemplates`、`savePrintTemplate`、`deletePrintTemplate` 和 `qrcodePrintHtmlUrl`。

- [ ] **Step 2: 实现 SKU 发码弹窗**

弹窗包含活动名称、批次名称、SKU 搜索表格和已选 SKU 清单。每行显示品牌、货号、品名、颜色、尺码、主识别码，填写数量和序号长度。提交前显示总数量；数量为空、为 0 或总数量超过 200000 时禁止提交。成功后关闭弹窗并刷新批次列表。

- [ ] **Step 3: 实现模板管理和打印预览**

模板表单只暴露单列标签配置：名称、宽高、边距、QR 尺寸、布局、字号、字段复选框、底部文案、是否默认。右侧按毫米比例显示预览；预计溢出时提示减少字段或调小字号，不改变实际打印尺寸。

打印弹窗选择模板、SKU 和序号范围，显示预计枚数。点击“生成打印页”时先打开空白窗口，再通过带鉴权的 `request` 获取 HTML 文本并写入窗口：

```ts
const printWindow = window.open('', '_blank');
const html = await request({ url: printUrl, method: 'get', responseType: 'text' });
printWindow?.document.open();
printWindow?.document.write(html);
printWindow?.document.close();
```

- [ ] **Step 4: 构建 Admin**

```bash
export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
cd admin
npm run build:prod
```

Expected: Vite 生产构建成功，无 TypeScript 或模板编译错误。

---

## Task 6: 阶段一回归、OEM 种子和文档

**Files:**
- Modify: `docs/PRD.md`
- Modify: `docs/API.md`
- Modify: `docs/DATA-DICTIONARY.md`
- Modify: `docs/DEV-ENV.md`
- Modify: `docs/DEPLOY.md`
- Regenerate: `server/script/sql/fawrs/fawrs-oem-seed.sql`

- [ ] **Step 1: 更新业务定义**

把“活码=条码+序号”的旧描述改为“系统溯源码全局发号并关联 SKU；厂家条码/唯一码仅用于商品识别”。补充外部 POS 边界、单列标签尺寸、打印范围和 `traceCodes/skuId` 提交契约。

- [ ] **Step 2: 重新生成 OEM 种子**

```bash
MYSQL_BIN=/usr/local/mysql/bin/mysql \
MYSQLDUMP=/usr/local/mysql/bin/mysqldump \
MYSQL_PASS=133301 \
deploy/gen-oem-seed.sh
```

Expected: 脚本连续执行 V1–V27，生成的 OEM 种子包含 `qrcode_trace_sequence`、`qrcode_batch_item` 和 `qrcode_print_template`。不得手工编辑 `fawrs-oem-seed.sql`。

- [ ] **Step 3: 运行阶段一后端回归**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest='Qrcode*Test,ProductImportIntegrationTest,Sale*Test' \
  -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: 所有匹配的活码、商品和销售测试通过，且 Maven 输出实际执行测试数大于 0。

- [ ] **Step 4: 构建 H5 和微信小程序**

```bash
export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
cd app
npm run build:h5
npm run build:mp-weixin
test -f dist/build/h5/index.html
test -f dist/build/mp-weixin/app.json
```

Expected: 两个平台均构建成功；H5 `index.html` 的资源前缀仍为 `/h5/`。

- [ ] **Step 5: 阶段一人工验收**

在测试库依次完成：导入含两个 SKU 的商品 Excel → 各生成 2 枚码 → 下载码值确认全局唯一 → 打印 `40×30mm` 标签 → 店员扫一枚码上报 → 重复扫描被拦截 → 退货回滚未领奖码 → 旧 `c+s` 链接仍能打开。记录实际页面、请求和结果；未执行的人工项不得标记为通过。

---

## Task 7: V28 查询索引、溯源码分页与完整详情

**Files:**
- Create: `server/script/sql/fawrs/V28__fawrs_qrcode_record_index.sql`
- Create: `qrcode/dto/QrcodeCodeQuery.java`
- Create: `qrcode/dto/QrcodeCodeView.java`
- Create: `qrcode/dto/QrcodeCodeDetailView.java`
- Create: `qrcode/service/QrcodeRecordService.java`
- Create: `qrcode/controller/QrcodeRecordController.java`
- Modify: `qrcode/domain/QrcodeScanLog.java`
- Modify: `qrcode/domain/QrcodeClaimLog.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeRecordIntegrationTest.java`

**Interfaces:**
- Produces: `GET /fawrs/qrcode/record/code/page`，参数为 `pageNum/pageSize/activityId/batchId/keyword/status/merchantId/storeId/startTime/endTime`，返回 `TableDataInfo<QrcodeCodeView>`。
- Produces: `GET /fawrs/qrcode/record/code/{id}`，返回 `R<QrcodeCodeDetailView>`。
- Produces: `QrcodeRecordService.codePage(QrcodeCodeQuery query, PageQuery pageQuery)` 与 `codeDetail(Long codeId)`。
- Produces: `QrcodeCodeView` 字段 `id/traceCode/barcode/productId/skuId/productCode/productName/colorName/sizeName/activityId/activityName/batchId/batchName/status/reportOrderNo/reportTime/claimAmount/claimTime/createTime`。
- Produces: `QrcodeCodeDetailView` 包含 `code`、`product`、`saleOrder`、`merchant`、`store`、`scanLogs`、`bindings`、`claimLogs`、`timeline`；Task 14 再增加 `paymentOrders`。

- [ ] **Step 1: 写查询和数据范围失败测试**

在新建 `QrcodeRecordIntegrationTest` 中复用 `fawrs-qrreport-seed.sql`，再补充第二个商家、第二个门店及一个只有门店 A1 权限的子账号。核心断言：

```java
@Test
void codePageAndDetailRespectMerchantAndStoreScope() throws Exception {
    String adminToken = loginAdmin();
    JsonNode all = getCodePage(adminToken, "");
    assertTrue(all.at("/total").asInt() >= 2);

    String scopedToken = loginScopedUser();
    JsonNode storeOnly = getCodePage(scopedToken, "");
    assertTrue(storeOnly.at("/total").asInt() >= 1);
    for (JsonNode row : storeOnly.at("/rows")) {
        assertEquals(900001L, row.at("/storeId").asLong(), "不得返回授权门店外的溯源码");
    }

    long otherCodeId = codeIdReportedAtStore900002();
    mockMvc.perform(get("/fawrs/qrcode/record/code/{id}", otherCodeId)
            .header("clientid", ADMIN_CLIENT_ID)
            .header("Authorization", "Bearer " + scopedToken))
        .andExpect(status().isForbidden());
}
```

另写 `codeDetailContainsSkuSnapshotReportAndTimeline`：详情必须包含 SKU、商家、门店、上报单、扫码日志和至少一个 `report` 时间线节点；跨租户 ID 返回 404。

- [ ] **Step 2: 运行测试确认失败**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=QrcodeRecordIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: 编译失败或接口返回 404，因为 `QrcodeRecordController` 尚不存在。

- [ ] **Step 3: 编写并应用 V28**

```sql
alter table qrcode_unique_code
    add key idx_quc_report_order (report_order_no),
    add key idx_quc_create_time (tenant_id, create_time);

alter table qrcode_scan_log
    add key idx_qsl_scene_time (tenant_id, scene, create_time),
    add key idx_qsl_result_time (tenant_id, result, create_time);

alter table qrcode_claim_log
    add key idx_qcl_create_time (tenant_id, create_time),
    add key idx_qcl_status (tenant_id, status);

insert into sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache,
                      menu_type, visible, status, perms, icon, create_by, create_time, remark)
values (901302, '活码记录导出', 9013, 2, '', null, 1, 0, 'F', '0', '0',
        'fawrs:qrcode:export', '#', 1, now(), '溯源码、扫码和领取发放记录导出');

update sys_tenant_package
set menu_ids = concat(menu_ids, ',901302')
where package_id = 900001
  and find_in_set('9013', menu_ids)
  and not find_in_set('901302', menu_ids);

insert into sys_role_menu (role_id, menu_id)
select role_id, 901302
from sys_role r
where r.tenant_id <> '000000'
  and r.role_key in ('admin', 'ops')
  and not exists (select 1 from sys_role_menu rm where rm.role_id = r.role_id and rm.menu_id = 901302);
```

确认 Task 2 已将 `901301` 加入新企业默认角色；本任务再把 `901302` 加入 `TenantDefaultRoleService` 的 `ops` 菜单列表。只读角色和 demo 角色不加入。对已有企业由 V28 迁移补导出权，对新开户企业由默认角色服务补权。

应用迁移：

```bash
MYSQL_PWD=133301 /usr/local/mysql/bin/mysql -h127.0.0.1 -uroot \
  fawrs_test < server/script/sql/fawrs/V28__fawrs_qrcode_record_index.sql
```

- [ ] **Step 4: 实现分页、SKU 快照和数据范围**

`QrcodeCodeQuery` 使用可空字段，时间范围映射到 `qrcode_unique_code.create_time`。关键字按 `unique_value`、`barcode`、`report_order_no` 模糊匹配；`merchantId/storeId` 与数据范围都通过销售上报历史过滤，不能只看当前 `status=1`，因为退货后码状态可能回到 `0`。

对非全部数据范围的用户追加相关子查询。以下 `scopeSql` 中的 ID 由 `UserScopeService` 从数据库读取并拼接为数字，禁止接收请求参数拼接：

```java
UserScope scope = userScopeService.current();
if (!scope.all()) {
    String orderScope = userScopeService.storeScopeSql(scope, "so.merchant_id", "so.store_id");
    wrapper.apply("exists (select 1 from sale_order_qrcode soq "
        + "join sale_order so on so.id = soq.order_id "
        + "where soq.code_id = qrcode_unique_code.id and " + orderScope + ")");
}
```

分页结果按本页 `activityId/batchId/skuId/reportOrderNo` 批量查询名称和订单，避免逐行 N+1。商品信息优先从 `qrcode_batch_item.product_snapshot` 读取；没有批次明细的历史码再查 `product_sku/product`，仍不存在时只显示已保存的 `barcode`，不得伪造 SKU。

详情先按 ID 和当前租户查码，再使用同一授权子查询或 `userScopeService.checkStoreVisible` 校验当前上报单。跨租户查不到统一抛 `ServiceException("溯源码不存在", 404)`；已存在但不在数据范围抛 403。时间线由以下事件按时间排序：

```text
created 发码时间
scan     每次扫码（正常/异常）
reported 首次上报时间与销售单号
bind     每次加微绑定
claimed  领奖成功时间、金额和发放单号
```

退货明细没有逐枚溯源码外键，首版不得凭 SKU 和数量猜测某枚码发生退货；退货记录仍可在销售单详情查看，不进入逐码时间线。

- [ ] **Step 5: 开放只读接口并运行测试**

```java
@RestController
@RequestMapping("/fawrs/qrcode/record")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:qrcode:list")
public class QrcodeRecordController {

    private final QrcodeRecordService recordService;

    @GetMapping("/code/page")
    public TableDataInfo<QrcodeCodeView> codePage(QrcodeCodeQuery query, PageQuery pageQuery) {
        return recordService.codePage(query, pageQuery);
    }

    @GetMapping("/code/{id}")
    public R<QrcodeCodeDetailView> codeDetail(@PathVariable Long id) {
        return R.ok(recordService.codeDetail(id));
    }
}
```

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=QrcodeRecordIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: 分页、详情、SKU 快照、跨租户和门店范围断言全部通过。

- [ ] **Step 6: 检查工作区**

```bash
git diff --check
git status --short
```

Expected: 本任务改动完整，无 SQL 生成文件手工修改，无空白错误。

---

## Task 8: 扫码/领取记录、统一筛选和三类 Excel 导出

**Files:**
- Modify: `qrcode/service/QrcodeRecordService.java`
- Modify: `qrcode/controller/QrcodeRecordController.java`
- Create: `qrcode/dto/QrcodeScanLogView.java`
- Create: `qrcode/dto/QrcodeClaimLogView.java`
- Create: `qrcode/dto/QrcodeScanQuery.java`
- Create: `qrcode/dto/QrcodeClaimQuery.java`
- Create: `qrcode/dto/QrcodeCodeExportRow.java`
- Create: `qrcode/dto/QrcodeScanExportRow.java`
- Create: `qrcode/dto/QrcodeClaimExportRow.java`
- Modify: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeRecordIntegrationTest.java`

**Interfaces:**
- Produces: `GET /fawrs/qrcode/record/scan/page` 与 `/claim/page`。
- Produces: `GET /fawrs/qrcode/record/code/export`、`/scan/export`、`/claim/export`，均使用与分页相同的筛选参数。
- Produces: `QrcodeRecordService.scanPage(QrcodeScanQuery query, PageQuery pageQuery)`、`claimPage(QrcodeClaimQuery query, PageQuery pageQuery)`、`exportCodes(QrcodeCodeQuery query, HttpServletResponse response)`、`exportScans(QrcodeScanQuery query, HttpServletResponse response)`、`exportClaims(QrcodeClaimQuery query, HttpServletResponse response)`。
- Produces: 三个导出接口要求 `fawrs:qrcode:export`；只读用户有 `list` 但无 `export` 时返回 403。

- [ ] **Step 1: 写异常扫码和导出权限测试**

```java
@Test
void scanAndClaimRecordsIncludeAbnormalResultsAndExportUsesSameScope() throws Exception {
    String adminToken = loginAdmin();
    mockMvc.perform(get("/fawrs/qrcode/record/scan/page")
            .header("clientid", ADMIN_CLIENT_ID)
            .header("Authorization", "Bearer " + adminToken)
            .param("result", "abnormal"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[0].result").value("abnormal"))
        .andExpect(jsonPath("$.rows[0].reason").isNotEmpty());

    String scopedToken = loginScopedUser();
    mockMvc.perform(get("/fawrs/qrcode/record/code/export")
            .header("clientid", ADMIN_CLIENT_ID)
            .header("Authorization", "Bearer " + scopedToken))
        .andExpect(status().isForbidden());
}
```

另写导出内容测试：响应为 Excel MIME，工作簿包含“溯源码、SKU、状态、上报单号、门店、领奖金额、发放单号”列；带 `merchantId` 筛选时，导出的码全部属于该商家。

- [ ] **Step 2: 运行测试确认失败**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=QrcodeRecordIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: `/scan/page` 和导出接口返回 404，或权限断言失败。

- [ ] **Step 3: 实现扫码与领取查询**

扫码记录支持 `activityId/codeId/scene/result/keyword/startTime/endTime`。`keyword` 匹配 `unique_value/reason/scanner_id/ip`；`scene` 只接受 `store_report/claim`，`result` 只接受 `normal/abnormal`，非法值返回参数错误。返回 `id/time/scene/result/reason/traceCode/codeId/storeId/merchantId/scannerType/scannerIdMasked/ip/userAgent`。

领取记录支持 `activityId/codeId/status/channel/keyword/startTime/endTime`。现有 `qrcode_claim_log.status` 仍按 `0 成功/1 失败` 展示；Task 14 起同时返回支付单的 `PROCESSING/UNKNOWN/SUCCESS/FAILED`，不能把 `UNKNOWN` 显示成明确失败。

两类记录都先通过当前可见码 ID 集合或相关子查询限定数据范围。为避免超大 `IN` 条件，沿用 Task 7 的 `exists sale_order_qrcode → sale_order` 条件；没有上报历史的码只对全部数据范围用户可见。

- [ ] **Step 4: 实现共享查询条件和 Excel 导出**

分页和导出必须调用同一个 `buildCodeWrapper`、`buildScanWrapper`、`buildClaimWrapper`，禁止另写一套容易遗漏数据范围的导出 SQL。导出 DTO 使用 `@ExcelProperty` 和 `@ExcelIgnoreUnannotated`，金额列在 Java 中由分转换为元并保留两位小数，手机号、IP、UA 和外部联系人按现有脱敏工具处理。

Controller 方法示例：

```java
@GetMapping("/code/export")
@SaCheckPermission("fawrs:qrcode:export")
public void exportCodes(QrcodeCodeQuery query, HttpServletResponse response) {
    recordService.exportCodes(query, response);
}
```

`scan/export`、`claim/export` 使用相同注解。文件名分别为 `溯源码明细-yyyyMMddHHmmss.xlsx`、`扫码记录-...xlsx`、`领取发放记录-...xlsx`，并对中文文件名使用 `URLEncoder`。

- [ ] **Step 5: 运行测试**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=QrcodeRecordIntegrationTest,QrcodeSchemaIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: 扫码异常原因、领取状态、导出列、导出权限和数据范围测试全部通过。

---

## Task 9: Admin 运营记录页签与溯源时间线

**Files:**
- Create: `admin/src/api/fawrs/qrcodeRecord.ts`
- Create: `admin/src/views/fawrs/qrcode/components/CodeRecordTab.vue`
- Create: `admin/src/views/fawrs/qrcode/components/ScanRecordTab.vue`
- Create: `admin/src/views/fawrs/qrcode/components/ClaimRecordTab.vue`
- Create: `admin/src/views/fawrs/qrcode/components/CodeDetailDrawer.vue`
- Modify: `admin/src/views/fawrs/qrcode/index.vue`

**Interfaces:**
- Consumes: Task 7、8 的六个查询/导出端点和详情模型。
- Produces: 活动与批次页之后的“运营记录”区域；码明细行可打开时间线抽屉。

- [ ] **Step 1: 定义前端 API 类型**

```ts
export interface QrcodeCodeQuery {
  pageNum: number;
  pageSize: number;
  activityId?: number;
  batchId?: number;
  keyword?: string;
  status?: string;
  merchantId?: number;
  storeId?: number;
  startTime?: string;
  endTime?: string;
}

export function pageCodeRecords(query: QrcodeCodeQuery) {
  return request({ url: '/fawrs/qrcode/record/code/page', method: 'get', params: query });
}

export function getCodeRecord(id: number): AxiosPromise<QrcodeCodeDetail> {
  return request({ url: `/fawrs/qrcode/record/code/${id}`, method: 'get' });
}
```

同时定义 `pageScanRecords`、`pageClaimRecords` 和三个 `xxxExportUrl(query)`。导出必须通过现有 `download` 工具携带鉴权和 `clientid`，不能把 token 拼进 URL。

- [ ] **Step 2: 实现三个记录页签**

`CodeRecordTab` 提供活动、批次、状态、商家、门店、时间和关键字筛选；列包括溯源码、商品（货号/品名/颜色/尺码）、批次、状态、上报门店、上报单号、上报时间、领奖金额和领奖时间。“详情”打开 `CodeDetailDrawer`。

`ScanRecordTab` 提供场景、结果、原因/关键字和时间筛选；异常行使用红色标签，正常行使用绿色标签。`ClaimRecordTab` 提供通道、状态、时间和关键字筛选；金额以元显示，`UNKNOWN/PROCESSING` 显示“发放处理中/结果待确认”，不得显示为失败。

三个页签共用活动选项。商家和门店选择复用现有组织 API；选择商家后清空不属于该商家的门店。没有导出权限时通过 `v-hasPermi="['fawrs:qrcode:export']"` 隐藏按钮，但后端仍做最终鉴权。

- [ ] **Step 3: 实现详情时间线**

抽屉顶部展示大号溯源码、状态和“复制”按钮；商品区展示品牌、货号、品名、颜色、尺码、厂家主条码和吊牌价；销售区展示商家、门店、上报单号和上报时间；记录区使用 `el-timeline` 展示 `timeline`。加微绑定只显示脱敏 external_userid，领取记录显示金额、商户单号和失败原因。

Task 14 完成后，在同一抽屉增加“发放单”表格和“同步结果”按钮；本任务先保留 `paymentOrders` 为空时的空状态，不虚构按钮行为。

- [ ] **Step 4: 构建 Admin**

```bash
export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
cd admin
npm run build:prod
```

Expected: 生产构建成功，无 TypeScript、模板编译或未使用变量错误。

- [ ] **Step 5: 人工验收阶段二**

使用企业管理员和受限门店子账号分别登录：管理员可看全部授权数据并导出；门店账号只能看到授权门店相关码，直接访问其他码 ID 返回 403；只读角色可查询但无生成、修改和导出按钮。记录筛选、详情时间线和导出文件的实际结果，未执行项保持未勾选。

---

## Task 10: V29 加微意图、支付单、资金锁与凭证字段

**Files:**
- Create: `server/script/sql/fawrs/V29__fawrs_wework_redpack_order.sql`
- Create: `qrcode/domain/QrcodeAddIntent.java`
- Create: `qrcode/domain/QrcodePaymentOrder.java`
- Create: `qrcode/mapper/QrcodeAddIntentMapper.java`
- Create: `qrcode/mapper/QrcodePaymentOrderMapper.java`
- Modify: `qrcode/domain/QrcodeUniqueCode.java`
- Modify: `qrcode/domain/QrcodeWeworkBind.java`
- Modify: `qrcode/domain/TenantWeworkConfig.java`
- Modify: `qrcode/service/TenantWeworkConfigService.java`
- Modify: `qrcode/controller/WeworkConfigController.java`
- Modify: `admin/src/api/fawrs/weworkConfig.ts`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodePaymentSchemaIntegrationTest.java`

**Interfaces:**
- Produces: `QrcodePaymentOrder.STATUS_PROCESSING/UNKNOWN/SUCCESS/FAILED`。
- Produces: `QrcodePaymentOrder.mchBillNo`，格式为 `mchId + yyyyMMdd + 10位以上发放单ID`。
- Produces: `QrcodeUniqueCode.claimInflightNo` 与 `claimBindId`。
- Produces: `TenantWeworkConfigService.redpackReady(config)` 与 `contactReady(config)`；原有 `ready(config)` 保留为基础企微配置检查，不再作为是否可真实发红包的依据。
- Produces: `POST /fawrs/wework-config/pay-cert`，`multipart file=PKCS12证书&password=证书密码`，证书和密码均加密保存，接口不回显证书内容。

- [ ] **Step 1: 写结构和凭证脱敏测试**

```java
@Test
void v29PaymentTablesAndEncryptedConfigColumnsExist() {
    assertEquals(1, tableExists("qrcode_add_intent"));
    assertEquals(1, tableExists("qrcode_payment_order"));
    assertEquals(1, columnExists("qrcode_unique_code", "claim_inflight_no"));
    assertEquals(1, columnExists("tenant_wework_config", "api_v2_key_enc"));
    assertEquals(1, columnExists("tenant_wework_config", "pay_cert_enc"));
    assertEquals(1, indexNonUnique("qrcode_payment_order", "uk_qpo_mch_billno", 0));
}

@Test
void paymentSecretsNeverReturnedInMaskedView() throws Exception {
    loginTenantAdmin();
    mockMvc.perform(get("/fawrs/wework-config").header("Authorization", "Bearer " + token)
            .header("clientid", ADMIN_CLIENT_ID))
        .andExpect(jsonPath("$.data.apiV2Key").doesNotExist())
        .andExpect(jsonPath("$.data.paySecret").doesNotExist())
        .andExpect(jsonPath("$.data.payCertEnc").doesNotExist())
        .andExpect(jsonPath("$.data.hasApiV2Key").isBoolean())
        .andExpect(jsonPath("$.data.hasPayCert").isBoolean());
}
```

- [ ] **Step 2: 运行结构测试确认失败**

Expected: 因表或字段不存在而失败；Java 实体尚未创建时也可能先出现编译失败，均属于预期红灯。

- [ ] **Step 3: 编写并应用 MySQL 5.7 迁移**

```sql
create table qrcode_add_intent (
    id               bigint auto_increment primary key,
    tenant_id        varchar(20)  not null,
    code_id          bigint       not null,
    unique_value     varchar(64)  not null,
    state_hash       char(64)     not null comment '随机state的SHA-256',
    status           varchar(16)  not null default 'CREATED' comment 'CREATED/ADDED/EXPIRED',
    config_id        varchar(64)  null,
    qr_url           varchar(500) null,
    external_userid  varchar(64)  null,
    expire_time      datetime     not null,
    added_time       datetime     null,
    create_time      datetime     null,
    unique key uk_qai_state_hash (state_hash),
    key idx_qai_code (tenant_id, code_id, status)
) engine = innodb comment = '按溯源码创建的临时加微意图';

create table qrcode_payment_order (
    id                 bigint auto_increment primary key,
    tenant_id          varchar(20)  not null,
    code_id            bigint       not null,
    unique_value       varchar(64)  not null,
    activity_id        bigint       not null,
    bind_id            bigint       not null,
    user_hash          char(64)     not null comment 'external_userid稳定哈希',
    mch_billno         varchar(32)  null comment '本地事务内按发放单ID回填',
    amount_fen         int          not null,
    channel            varchar(20)  not null default 'wework_redpack',
    status             varchar(16)  not null comment 'PROCESSING/UNKNOWN/SUCCESS/FAILED',
    channel_order_no   varchar(128) null,
    fail_code          varchar(64)  null,
    fail_reason        varchar(500) null,
    query_count        int          not null default 0,
    last_query_time    datetime     null,
    next_query_time    datetime     null,
    request_time       datetime     null,
    success_time       datetime     null,
    create_time        datetime     null,
    update_time        datetime     null,
    unique key uk_qpo_mch_billno (mch_billno),
    key idx_qpo_tenant_activity (tenant_id, activity_id, status),
    key idx_qpo_code (code_id),
    key idx_qpo_user_activity (tenant_id, activity_id, user_hash, status),
    key idx_qpo_next_query (status, next_query_time)
) engine = innodb comment = '企微红包发放单（原商户单号幂等查询）';

alter table qrcode_unique_code
    add column claim_inflight_no varchar(32) null comment '发放锁：当前商户单号' after claim_time,
    add column claim_bind_id     bigint      null comment '本次领奖绑定id' after claim_inflight_no,
    add key idx_quc_claim_inflight (claim_inflight_no);

alter table qrcode_wework_bind
    add column intent_id           bigint       null after id,
    add column external_userid_hash char(64)     null after external_userid,
    add column openid_enc          varchar(500) null comment '转换后的微信openid（AES）' after external_userid_hash,
    add column openid_error        varchar(200) null after openid_enc,
    add unique key uk_qwb_intent (intent_id),
    add key idx_qwb_user_hash (tenant_id, external_userid_hash);

update qrcode_wework_bind
set external_userid_hash = sha2(external_userid, 256)
where external_userid_hash is null;

alter table tenant_wework_config
    add column contact_userids        varchar(500) null comment '临时联系我接待成员userid，逗号分隔' after contact_qr_url,
    add column pay_agent_id           varchar(64)  null comment '企微支付应用agentid' after agent_id,
    add column pay_secret_enc         varchar(500) null comment '企微支付应用secret（AES）' after pay_agent_id,
    add column api_v2_key_enc         varchar(500) null comment '微信支付APIv2密钥（AES）' after api_v3_key_enc,
    add column pay_cert_enc           mediumblob   null comment '商户PKCS12证书（AES加密）' after api_v2_key_enc,
    add column pay_cert_password_enc  varchar(500) null comment '商户证书密码（AES）' after pay_cert_enc;
```

`uk_qpo_mch_billno` 允许事务提交前的多个 `NULL`，但回填后全局唯一。不得使用 `ADD COLUMN IF NOT EXISTS`。

保存文件后执行：

```bash
MYSQL_PWD=133301 /usr/local/mysql/bin/mysql -h127.0.0.1 -uroot \
  fawrs_test < server/script/sql/fawrs/V29__fawrs_wework_redpack_order.sql
```

Expected: 迁移成功；此时 Java 实体尚未补齐，结构测试仍可能因编译缺失而失败。

- [ ] **Step 4: 实现实体、Mapper 和配置加密**

实体字段必须与 SQL 驼峰映射一致。`QrcodeAddIntent.status` 使用 `CREATED/ADDED/EXPIRED` 常量；`QrcodePaymentOrder` 不使用 `@TableLogic`，发放记录不允许逻辑删除。两个 Mapper 继承 `BaseMapper<T>`；跨租户调度查询使用 `TenantHelper.ignore`，不要给全局发放单表关闭租户插件后在业务查询中遗漏 `tenant_id`。

`TenantWeworkConfigService` 增加：

```java
public boolean contactReady(TenantWeworkConfig c) {
    return msgReady(c) && StringUtils.isNotBlank(c.getContactUserids());
}

public boolean redpackReady(TenantWeworkConfig c) {
    return c != null && TenantWeworkConfig.PROVIDER_WEWORK.equals(c.getProvider())
        && StringUtils.isNotBlank(c.getCorpId())
        && StringUtils.isNotBlank(c.getCorpSecretEnc())
        && StringUtils.isNotBlank(c.getPayAgentId())
        && StringUtils.isNotBlank(c.getPaySecretEnc())
        && StringUtils.isNotBlank(c.getMchId())
        && StringUtils.isNotBlank(c.getApiV2KeyEnc())
        && c.getPayCertEnc() != null && c.getPayCertEnc().length > 0
        && StringUtils.isNotBlank(c.getPayCertPasswordEnc());
}
```

`apiV3Key` 保留给既有/后续商家转账能力，但不再作为企微企业红包的必填项。保存 `provider=wework` 时仍要求 `corpId/corpSecret/mchId` 基础项齐全，其余支付材料允许分步保存；未齐全时页面逐项显示缺失。证书上传时先用 `KeyStore.getInstance("PKCS12")` 和提交密码加载证书，成功后才调用现有 AES 加密并写入 `pay_cert_enc`。证书密码和所有 secret 传空均表示保持原值。

- [ ] **Step 5: 扩展配置 API 与 Admin 表单**

`WeworkConfigBody` 增加 `contactUserids/payAgentId/paySecret/apiV2Key/payCertPassword`，删除任何回传 `payCertEnc` 的字段。`maskedView` 只返回非敏感配置及：

```text
hasCorpSecret/hasPaySecret/hasApiV2Key/hasApiV3Key/hasPayCert/
hasPayCertPassword/contactReady/redpackReady/missingRedpackFields
```

Admin 配置页增加“客户联系”和“企业红包”分组，提供接待成员、支付应用 agentid/secret、APIv2 密钥、PKCS12 证书上传和证书密码输入。已配置材料只显示“已配置”，不显示明文；保存成功后清空 secret、密码和文件输入。

- [ ] **Step 6: 运行结构与配置测试**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=QrcodePaymentSchemaIntegrationTest,QrcodeRedpackIntegrationTest,WeworkLinkIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: 新字段和索引存在；旧测试按新的分步配置规则调整后通过；脱敏响应不包含任何密钥、证书或密码。

---

## Task 11: 临时联系我、state 回调绑定和签名领取票据

**Files:**
- Create: `qrcode/service/QrcodeContactWayService.java`
- Create: `qrcode/service/QrcodeClaimTicketService.java`
- Create: `qrcode/domain/QrcodeClaimTicket.java`
- Modify: `qrcode/service/WeworkApiClient.java`
- Modify: `qrcode/service/WeworkCallbackService.java`
- Modify: `qrcode/service/QrcodeLandingService.java`
- Modify: `qrcode/controller/QrcodeLandingController.java`
- Modify: `server/ruoyi-admin/src/main/resources/application.yml`
- Modify: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/WeworkLinkIntegrationTest.java`
- Modify: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeClaimIntegrationTest.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/WeworkClaimIntentIntegrationTest.java`

**Interfaces:**
- Produces: `QrcodeContactWayService.ContactQr createOrReuse(QrcodeUniqueCode code)`，record 字段为 `intentId/qrUrl/expireAt`。
- Produces: `QrcodeClaimTicketService.issue(Long bindId, Long codeId)` 与 `parse(String token)`；返回 `QrcodeClaimTicket(bindId, codeId, expiresAt)`，非法、过期或篡改返回明确业务异常。
- Produces: `GET /fawrs/qrcode/claim/ticket?token=...`，返回领奖 HTML；`POST /fawrs/qrcode/claim/do` 接受 `token` 作为领取票据。
- Produces: 回调只信任 `tenantId + SHA-256(state)` 命中的意图；固定 `contact_config_id`、OAuth code 或 URL 中的 `uid` 均不再视为加微凭证。

- [ ] **Step 1: 写 state、幂等回调和票据失败测试**

使用现有 `WeworkLinkIntegrationTest` 的本地 HTTP 桩和 `WXBizMsgCrypt` 构造加密事件。核心用例：

```java
@Test
void addContactCallbackBindsCodeByStateAndIsIdempotent() throws Exception {
    ContactQr qr = contactWayService.createOrReuse(reportedCode);
    String rawState = lastContactWayRequest().path("state").asText();

    postEncryptedAddContactEvent(TENANT_A, rawState, "wm-external-1", "WELCOME-1");
    postEncryptedAddContactEvent(TENANT_A, rawState, "wm-external-1", "WELCOME-1");

    assertEquals(1, bindCount(codeId, "wm-external-1"));
    assertEquals("ADDED", intentOf(qr.intentId()).getStatus());
    assertEquals(1, welcomeMessageCount());
    String ticketUrl = lastWelcomeTextUrl();
    assertTrue(ticketUrl.contains("/fawrs/qrcode/claim/ticket?token="));
    mockMvc.perform(get(ticketUrl.substring(ticketUrl.indexOf("/fawrs"))))
        .andExpect(status().isOk())
        .andExpect(content().string(org.hamcrest.Matchers.containsString("确认领取")));
}

@Test
void forgedStateAndTamperedTicketAreRejected() throws Exception {
    postEncryptedAddContactEvent(TENANT_A, "forged-state", "wm-external-x", "WELCOME-X");
    assertEquals(0, allBindCount());

    String token = claimTicketService.issue(bindId, codeId).token();
    assertThrows(ServiceException.class, () -> claimTicketService.parse(token + "x"));
}
```

另测：`expire_time` 已过的意图不绑定；同一 code 刷新落地页复用未过期的 `CREATED` 意图；不同租户相同 state 哈希不能串用；`wo` 开头的外部联系人在真正转换 openid 前给出“请使用微信用户身份”提示。

- [ ] **Step 2: 运行测试确认失败**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=WeworkClaimIntentIntegrationTest,WeworkLinkIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: 新服务不存在或回调仍只发固定文案，测试失败。

- [ ] **Step 3: 实现临时联系我 API**

在 `WeworkApiClient` 增加：

```java
public JSONObject addContactWay(TenantWeworkConfig config, String state, List<String> userIds) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("type", 2);
    body.put("scene", 2);
    body.put("is_temp", true);
    body.put("state", state);
    body.put("user", userIds);
    body.put("remark", "溯源码领奖");
    body.put("skip_verify", true);
    return postWithToken(config, "/cgi-bin/externalcontact/add_contact_way", body);
}
```

`createOrReuse` 先查该码最近一个 `CREATED` 且未过期的意图，命中则直接复用；否则生成至少 128 位随机熵的 URL-safe state，保存 `SHA-256(state)` 后调用企微。意图有效期固定 24 小时；企微返回的 `config_id/qr_code` 原样保存。API 失败时不保存可用二维码，落地页显示“暂时无法打开加微二维码，请稍后重试”，不得把固定二维码冒充本次绑定渠道。

- [ ] **Step 4: 改造加微回调**

`WeworkCallbackService.onEvent` 对 `add_external_contact` 按以下顺序处理：

1. 解析 `ExternalUserID/State/WelcomeCode`，state 为空直接忽略并记录异常日志。
2. 按 `tenantId + sha256(state)` 查询意图；查不到、已过期或 `codeId` 与意图不一致时拒绝绑定。
3. 意图已经 `ADDED` 时直接返回成功，不重复插入、不重复发送欢迎语。
4. 首次处理时插入 `qrcode_wework_bind`，写入 `intent_id`、external_userid 和 SHA-256 用户哈希；将意图更新为 `ADDED`。`uk_qwb_intent` 防止企微重推产生重复绑定。
5. 签发 24 小时有效的领取票据，把完整 URL 放入欢迎语文本；发送失败只记录错误，不回滚已完成的加微绑定，也不阻塞回调返回 `success`。

欢迎语使用明确文案：

```text
感谢添加企业微信。请点击下方链接完成正品核验并领取现金奖励：
{claimTicketUrl}
链接仅用于本次奖励领取，请勿转发给他人。
```

- [ ] **Step 5: 实现无状态领取票据**

票据 payload 固定为 `v1.{bindId}.{codeId}.{expiresAtEpochSecond}`，签名使用该租户 `qrcode_secret` 的 HMAC-SHA256 完整 32 位 hex：

```java
String payload = "v1." + bindId + "." + codeId + "." + expiresAt;
String token = payload + "." + hmacSha256Hex(tenantId, payload);
```

`parse` 先按 `codeId` 全局定位租户并切换 `TenantHelper.dynamic`，再校验版本、签名和过期时间；不接受调用方传入 `tenantId/externalUserid/openid`。票据只证明“哪个绑定获得了领奖资格”，不证明当前打开链接的人就是 external_userid；因此收款人始终从 `bindId` 读取，不能由请求参数覆盖。

- [ ] **Step 6: 移除 OAuth 自动绑定并保留显式 Mock**

删除 `oauthCallback` 中“OAuth 成功即插入 bind”的逻辑。生产 `provider=wework` 时：

- `/claim?c=&s=` 只展示“请先添加企业微信，并从欢迎语进入领奖页”，不再跳转 OAuth 自动绑定。
- `/claim/do` 必须提供有效 `token`；`uid`、`c/s` 不能单独作为领奖凭证。
- `/wework/mock-add` 仅在 `provider=mock` 时可用；wework 模式返回明确错误且不写绑定。
- 旧 `/r?c=&s=` 链接继续可用；历史无 SKU 码仍走旧商品快照和条码展示。

在 `application.yml` 的匿名访问列表加入 `/fawrs/qrcode/claim/ticket`；现有 `/fawrs/qrcode/r`、`/claim`、`/claim/do` 和回调路径保持可匿名访问，但管理端记录 API 仍必须鉴权。

- [ ] **Step 7: 运行测试和构建**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=WeworkClaimIntentIntegrationTest,WeworkLinkIntegrationTest,QrcodeClaimIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false

export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
cd ../app && npm run type-check
```

Expected: state 绑定、重复回调、伪造 state、票据防篡改和旧链接测试通过；App 类型检查通过。

---

## Task 12: 领取订单本地事务、预算冻结和防重状态机

**Files:**
- Create: `qrcode/service/QrcodeClaimOrderService.java`
- Create: `qrcode/service/QrcodePaymentService.java`
- Modify: `qrcode/gateway/RedpackGateway.java`
- Modify: `qrcode/gateway/RedpackService.java`
- Modify: `qrcode/gateway/MockRedpackGateway.java`
- Modify: `qrcode/service/QrcodeActivityService.java`
- Modify: `qrcode/service/QrcodeLandingService.java`
- Modify: `qrcode/controller/QrcodeLandingController.java`
- Modify: `integration/IntegrationProperties.java`
- Modify: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeClaimIntegrationTest.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeClaimOrderIntegrationTest.java`

**Interfaces:**
- Produces: `RedpackCommand(String tenantId, String externalUserid, String openid, String mchBillNo, int amountFen, String activityName)`。
- Produces: `RedpackResult(RedpackStatus status, String channelOrderNo, String failCode, String failReason)`，其中 `RedpackStatus` 只有 `SUCCESS/FAILED/UNKNOWN`。
- Produces: `RedpackService.send(RedpackCommand)` 与 `query(RedpackCommand)`；provider=wework 且材料不全直接抛配置异常，禁止降级 Mock。
- Produces: `QrcodeClaimOrderService.createOrder(QrcodeClaimTicket ticket)`、`markSuccess(orderId, channelOrderNo)`、`markFailed(orderId, failCode, reason)`、`markUnknown(orderId, failCode, reason)`、`findInflightByCode(codeId)`。
- Produces: `QrcodePaymentService.claimByTicket(token, ip, ua)`、`sendOrder(orderId)`、`syncOrder(orderId)`；`sendOrder` 没有外层数据库事务，远程调用不得包在 `createOrder/markXxx` 事务中。

- [ ] **Step 1: 写并发、预算和未知单失败测试**

测试用 `@MockitoBean RedpackService redpackService` 编排远程结果，避免真实付款；另保留一组显式 `provider=mock` 的全链路测试验证演示能力。

```java
@Test
void concurrentClaimsOnSameCodeCreateOnlyOnePaymentOrder() throws Exception {
    when(redpackService.send(any())).thenReturn(success());
    String token = ticketForReportedCode("SY0001", "wm-user-1");

    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch start = new CountDownLatch(1);
    Future<LandingModel> first = pool.submit(() -> { start.await(); return paymentService.claimByTicket(token, "127.0.0.1", "test"); });
    Future<LandingModel> second = pool.submit(() -> { start.await(); return paymentService.claimByTicket(token, "127.0.0.1", "test"); });
    start.countDown();
    first.get(10, TimeUnit.SECONDS);
    second.get(10, TimeUnit.SECONDS);

    assertEquals(1, paymentOrderCount(codeId));
    assertEquals(1, successPaymentOrderCount(codeId));
    assertEquals(QrcodeUniqueCode.STATUS_CLAIMED, codeOf("SY0001").getStatus());
    assertEquals(100L, activityOf(ACTIVITY_ID).getBudgetUsedFen());
}

@Test
void unknownResultKeepsBudgetAndLockAndNeverCreatesAnotherOrder() {
    when(redpackService.send(any())).thenReturn(unknown("SYSTEMERROR", "系统繁忙"));
    paymentService.claimByTicket(token, null, null);
    Long orderId = paymentOrderOf(codeId).getId();

    QrcodeUniqueCode afterUnknown = codeOf("SY0001");
    assertEquals("1", afterUnknown.getStatus());
    assertEquals(100L, activityOf(ACTIVITY_ID).getBudgetUsedFen());
    assertNotNull(afterUnknown.getClaimInflightNo());

    paymentService.claimByTicket(token, null, null);
    assertEquals(1, paymentOrderCount(codeId));

    when(redpackService.query(any())).thenReturn(success());
    paymentService.syncOrder(orderId);
    assertEquals("2", codeOf("SY0001").getStatus());
    assertEquals("SUCCESS", orderOf(orderId).getStatus());
}
```

另写：明确失败后预算从 100 释放为 0、锁被清除且允许创建新单；预算只剩 50 分时第二笔 100 分订单被拒绝；同一 external_userid 在 `perUserLimit=1` 时不能领第二个码；`mchBillNo` 符合 `mchId + yyyyMMdd + 10位ID` 且全局唯一；已领奖码和未上报码不能创建订单。

- [ ] **Step 2: 运行测试确认失败**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=QrcodeClaimOrderIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: 新服务或新状态不存在，编译失败或断言失败。

- [ ] **Step 3: 实现领取前校验和用户互斥**

`createOrder` 在一个本地事务中依次执行：

1. 根据 ticket 的 `bindId/codeId` 查询绑定和码，确保绑定属于该码、租户一致，且 external_userid 非空。
2. 码为 `2` 时抛出“该奖励已领取”；码为 `0` 时抛出“商品尚未完成销售登记”；码为 `1` 且 `claim_inflight_no` 非空时返回已有发放单，不新建。
3. 活动存在、启用、当前时间在领奖窗口内；订单商家在活动 `merchant_scope` 内。
4. 按活动规则计算金额，并再次校验金额不低于 `fawrs.qrcode.min-redpack-fen`（默认 100）。
5. 统计该用户在当前活动的非 `FAILED` 发放单和旧版成功 `claim_log`；达到 `per_user_limit` 时拒绝。旧日志的 external_userid 使用现有 `mask(uid)` 匹配。

在进入事务前使用 Redis 互斥锁 `global:fawrs:qrcode:claim:{tenantId}:{activityId}:{userHash}`，TTL 30 秒；获取失败提示“正在处理，请勿重复提交”。`finally` 只删除本次持有的锁。Redis 不可用时不放行无锁领取。

- [ ] **Step 4: 原子冻结预算、创建发放单并占用码锁**

预算更新必须使用数据库条件，不能先查后改：

```java
int updated = activityMapper.update(null, new LambdaUpdateWrapper<QrcodeActivity>()
    .eq(QrcodeActivity::getId, activityId)
    .and(w -> w.eq(QrcodeActivity::getBudgetLimitFen, 0L)
        .or(o -> o.apply("budget_used_fen + {0} <= budget_limit_fen", amountFen)))
    .setSql("budget_used_fen = budget_used_fen + " + amountFen));
if (updated != 1) {
    throw new ServiceException("活动红包预算不足");
}
```

先插入 `status=PROCESSING`、`mchBillNo=null` 的发放单，再按以下格式回填：

```java
String mchBillNo = config.getMchId() + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)
    + String.format("%010d", order.getId());
```

最后用条件更新占用码锁：

```java
int locked = uniqueCodeMapper.update(null, new LambdaUpdateWrapper<QrcodeUniqueCode>()
    .eq(QrcodeUniqueCode::getId, code.getId())
    .eq(QrcodeUniqueCode::getStatus, QrcodeUniqueCode.STATUS_REPORTED)
    .isNull(QrcodeUniqueCode::getClaimInflightNo)
    .set(QrcodeUniqueCode::getClaimInflightNo, mchBillNo)
    .set(QrcodeUniqueCode::getClaimBindId, bind.getId())
    .set(QrcodeUniqueCode::getUpdateTime, LocalDateTime.now()));
if (locked != 1) {
    throw new ServiceException("该奖品正在领取或已被领取");
}
```

任一步骤抛异常，整个本地事务回滚，包括预算、发放单和码锁。事务提交后才允许 `QrcodePaymentService` 发起远程调用。

- [ ] **Step 5: 实现三种结果转换**

`markSuccess` 在事务内仅允许 `PROCESSING/UNKNOWN → SUCCESS`，随后：

- 条件更新码：`id + claim_inflight_no=mchBillNo + status=1`，改为 `status=2`，写入 `claimAmount/claimTime/claimUser(脱敏)`。
- 写入成功 `qrcode_claim_log`，`success_uk=uniqueValue`；重复回调遇到唯一键冲突时按幂等成功处理。
- 保留 `budget_used_fen`，不再重复累加。

`markFailed` 仅允许 `PROCESSING/UNKNOWN → FAILED`，且必须收到明确业务失败或本地前置校验失败：

- 条件更新发放单为 `FAILED`，记录 `fail_code/fail_reason`。
- 仅当状态转换确实由非失败状态完成时，执行 `budget_used_fen = greatest(budget_used_fen - amountFen, 0)`。
- 仅清除该码上与本单匹配的 `claim_inflight_no/claim_bind_id`，码仍保持 `1`，允许重新发起。
- 写一条失败 `claim_log`，`success_uk=F-{orderId}-{随机串}`。

`markUnknown` 将订单置为 `UNKNOWN`（发送时）或保持 `PROCESSING/UNKNOWN`（查询仍处理中），记录失败码、查询次数和 `next_query_time`，但不释放预算、不清码锁、不写成功领奖记录。

- [ ] **Step 6: 编排远程调用并移除旧事务内付款**

`QrcodePaymentService.sendOrder` 读取发放单、绑定和租户配置，构造 `RedpackCommand`。Mock 通道只在 `provider=mock` 时返回成功；wework 配置不完整时在发起付款前抛错。对已经 `SUCCESS` 的订单直接返回成功，对 `FAILED` 订单不允许使用原单号重付；只有新建订单可以调用发送接口。

删除 `QrcodeLandingService.doClaim` 中“本地事务内直接调用 `redpackService.send`，异常后整单回滚”的旧逻辑。Controller 的 `POST /claim/do` 改为接收 `token` 并调用 `claimByTicket`，根据结果渲染：

```text
SUCCESS  领取成功与金额、溯源信息
PROCESSING / UNKNOWN  奖励发放处理中，请稍后在原链接查看，勿重复提交
FAILED   明确失败原因；允许重新点击领取（若活动仍有效）
```

`QrcodeActivityService.validateRewardRule` 读取 `fawrs.qrcode.min-redpack-fen`，固定金额和随机区间下限都不得低于该值；默认配置为 100。已有低于下限的活动可继续展示历史记录，但启用或修改规则时必须补足。

- [ ] **Step 7: 运行状态机回归**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=QrcodeClaimOrderIntegrationTest,QrcodeClaimIntegrationTest,QrcodeRedpackIntegrationTest,SaleReturnIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: 并发防重、预算原子性、限领、未知单锁、失败释放和退货回滚测试全部通过。退货遇到 `claim_inflight_no` 非空时仍按 Task 3 规则拒绝回滚。

---

## Task 13: 企微 external_userid 转 openid 与真实企业红包通道

**Files:**
- Create: `qrcode/gateway/WeworkPaySigner.java`
- Create: `qrcode/gateway/WeworkMerchantTls.java`
- Modify: `qrcode/gateway/WeworkRedpackGateway.java`
- Modify: `qrcode/service/WeworkApiClient.java`
- Modify: `qrcode/service/TenantWeworkConfigService.java`
- Modify: `qrcode/service/QrcodePaymentService.java`
- Modify: `integration/IntegrationProperties.java`
- Modify: `docs/WECHAT-COM-MAPPING.md`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/WeworkRedpackGatewayTest.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/WeworkRedpackHttpIntegrationTest.java`

**Interfaces:**
- Produces: `WeworkApiClient.convertToOpenid(TenantWeworkConfig config, String externalUserid)`，返回微信 `openid`。
- Produces: `WeworkPaySigner.signPay(Map<String,String> params, String apiV2Key)` 与 `signWorkWx(Map<String,String> params, String paySecret)`。
- Produces: `WeworkRedpackGateway.send(RedpackCommand)` 和 `query(RedpackCommand)`，不再抛出“契约先行”，也不包含 Mock 降级。
- Produces: `fawrs.integration.qrcode.pay-api-base`，默认 `https://api.mch.weixin.qq.com`；测试可指向本地 HTTP 桩。

- [ ] **Step 1: 写签名、报文和错误分类测试**

```java
@Test
void paySignUsesSortedNonEmptyParametersAndApiV2Key() {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("b", "2");
    params.put("a", "1");
    params.put("empty", "");
    assertEquals("1F95E313995D1AF940B798647052F7BD",
        signer.signPay(params, "test-key"));
}

@Test
void classifiesTimeoutAndSystemErrorAsUnknownButBalanceFailureAsFailed() {
    assertEquals(RedpackStatus.UNKNOWN, gateway.classifyTransportError(new SocketTimeoutException()));
    assertEquals(RedpackStatus.UNKNOWN, gateway.classifyReturnCode("FAIL", "SYSTEMERROR"));
    assertEquals(RedpackStatus.FAILED, gateway.classifyReturnCode("FAIL", "NOTENOUGH"));
}
```

HTTP 桩测试必须断言：请求路径分别为 `/mmpaymkttransfers/sendworkwxredpack` 和 `/mmpaymkttransfers/queryworkwxredpack`；同一 `mch_billno` 在发送和查询中完全一致；请求不含明文 APIv2 密钥、支付 secret 或证书密码；`return_code=SUCCESS/result_code=SUCCESS` 才映射为成功。另覆盖 XML 畸形、空响应、HTTP 500 和重复单号响应。

- [ ] **Step 2: 运行测试确认失败**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=WeworkRedpackGatewayTest,WeworkRedpackHttpIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: `WeworkRedpackGateway` 仍抛“契约先行”，测试失败。

- [ ] **Step 3: 实现 openid 转换与加密缓存**

`WeworkApiClient` 增加：

```java
public String convertToOpenid(TenantWeworkConfig config, String externalUserid) {
    if (externalUserid != null && externalUserid.startsWith("wo")) {
        throw new ServiceException("该企微外部联系人暂不支持领取，请使用微信用户身份扫码");
    }
    JSONObject json = postWithToken(config, "/cgi-bin/externalcontact/convert_to_openid",
        Map.of("external_userid", externalUserid));
    String openid = json.getStr("openid");
    if (StringUtils.isBlank(openid)) {
        throw new ServiceException("企微外部联系人转换 openid 失败");
    }
    return openid;
}
```

`QrcodePaymentService` 在创建预算订单前调用 `ensureOpenid(bind)`：已有 `openidEnc` 时解密复用；没有时调用转换并加密写回。网络超时发生在付款前，不创建发放单、不冻结预算，可让顾客直接重试。明确的非微信用户错误在 `openidError` 记录原因，不调用红包接口。

- [ ] **Step 4: 实现 APIv2 与 workwx_sign**

`signPay` 的规范步骤固定为：剔除 `sign/workwx_sign`、空值和 null；按参数名 ASCII 升序；拼接 `k1=v1&k2=v2`；追加 `&key={apiV2Key}`；MD5 后转大写。字符编码统一 UTF-8。

`workwx_sign` 使用支付应用 secret，严格按企业微信“发送企业红包”官方报文的参与字段和顺序生成，与微信支付 `sign` 分开计算。实现时以官方文档的请求示例逐项核对 `mch_id/wxappid或支付应用标识/wxxspay_appid/corpid` 等字段名称，不能沿用旧骨架中未经证实的 `sendworkredpack` 路径或 `wxxspay_appid` 猜测。将最终确认的字段表和签名原文格式写入 `docs/WECHAT-COM-MAPPING.md`，并保留一个不包含真实密钥的请求示例。

`nonce_str` 使用 32 位以内随机串；`client_ip` 传服务器出口 IP 或配置的稳定本机 IP；`act_name` 使用活动名并截断到官方长度；`wishing/remark` 使用经审核的合规文案，不包含诱导分享表述。金额单位为分，`total_num=1`。

- [ ] **Step 5: 实现双向 TLS 和 XML 收发**

`WeworkMerchantTls` 从 `payCertEnc` 解密 PKCS12 字节，从 `payCertPasswordEnc` 解密密码，构造 `KeyManagerFactory` 和 `SSLContext`。不得把证书写到磁盘或在日志中打印证书内容。使用 JDK `HttpsURLConnection` 发送 UTF-8 XML，连接超时 8 秒、读取超时 15 秒；`pay-api-base` 为本地 `http://` 测试地址时不加载证书，生产 `https://api.mch.weixin.qq.com` 必须使用双向 TLS。

响应解析复用禁止 DOCTYPE 的 XML 安全配置。错误分类规则：

```text
明确成功：return_code=SUCCESS 且 result_code=SUCCESS
明确失败：return_code=FAIL 且非通信/系统错误，或 result_code=FAIL 且错误码属于参数、签名、余额、风险、账户等确定业务失败
未知结果：连接/读取超时、HTTP 5xx、空响应、XML 无法解析、SYSTEMERROR 等系统错误、重复单号但无法立即确认状态
处理中：查询接口返回 PROCESSING/SENDING 等未最终状态，不释放预算
```

`NOTENOUGH` 必须保留明确错误码并提示运营充值；`mch_billno` 重复时调用查询接口确认原单，不得生成新单号。任何异常日志只记录租户、发放单 ID、商户单号、错误码和脱敏原因，不记录 openid、密钥、证书或完整敏感报文。

- [ ] **Step 6: 接入路由并运行真实通道桩测试**

`RedpackService` 按 `provider` 显式选择：

```java
if (TenantWeworkConfig.PROVIDER_MOCK.equals(config.getProvider())) {
    return mockGateway;
}
if (!configService.redpackReady(config)) {
    throw new ServiceException("企业微信红包配置不完整：" + String.join("、", missingFields));
}
return weworkGateway;
```

不得 catch 真实通道异常后改调 Mock。运行：

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=WeworkRedpackGatewayTest,WeworkRedpackHttpIntegrationTest,QrcodeClaimOrderIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: 签名、XML、TLS 配置加载、成功/失败/未知分类及原单号查询测试通过；测试环境没有真实证书时不得发起真实付款。

---

## Task 14: 发放结果定时查询、后台同步和对账导出

**Files:**
- Create: `qrcode/service/QrcodePaymentReconciliationJob.java`
- Create: `qrcode/controller/QrcodePaymentController.java`
- Create: `qrcode/dto/QrcodePaymentView.java`
- Create: `qrcode/dto/QrcodePaymentQuery.java`
- Create: `qrcode/dto/QrcodePaymentExportRow.java`
- Modify: `qrcode/service/QrcodeRecordService.java`
- Modify: `qrcode/dto/QrcodeCodeDetailView.java`
- Modify: `admin/src/api/fawrs/qrcodeRecord.ts`
- Modify: `admin/src/views/fawrs/qrcode/components/CodeDetailDrawer.vue`
- Create: `admin/src/views/fawrs/qrcode/components/PaymentRecordTab.vue`
- Modify: `admin/src/views/fawrs/qrcode/index.vue`
- Modify: `server/ruoyi-admin/src/test/resources/application-test.yml`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodePaymentReconciliationIntegrationTest.java`

**Interfaces:**
- Produces: `GET /fawrs/qrcode/payment/page`（绑定 `QrcodePaymentQuery + PageQuery`）、`GET /fawrs/qrcode/payment/{id}`、`POST /fawrs/qrcode/payment/{id}/sync`、`GET /fawrs/qrcode/payment/export`。
- Produces: `QrcodePaymentView` 字段 `id/mchBillNo/codeId/traceCode/activityId/activityName/bindId/externalUseridMasked/amountFen/status/channelOrderNo/failCode/failReason/queryCount/lastQueryTime/nextQueryTime/createTime/successTime`。
- Produces: `QrcodeCodeDetailView.paymentOrders`，元素类型为 `QrcodePaymentView`。
- Produces: 调度属性 `fawrs.qrcode.payment-query-enabled`，默认 `true`；测试配置为 `false`，测试手动调用 job，避免后台线程干扰。

- [ ] **Step 1: 写查询推进和跨租户测试**

```java
@Test
void reconciliationUsesOriginalBillNoAndNeverCreatesReplacementOrder() {
    QrcodePaymentOrder unknown = seedOrder("UNKNOWN", "202612060000000001", 100);
    when(redpackService.query(any())).thenReturn(processingThenSuccess());

    reconciliationJob.runOnce();
    reconciliationJob.runOnce();

    verify(redpackService, atLeastOnce()).query(argThat(cmd ->
        cmd.mchBillNo().equals("202612060000000001")));
    assertEquals(1, paymentOrderCount(unknown.getCodeId()));
    assertEquals("SUCCESS", orderOf(unknown.getId()).getStatus());
    assertEquals("2", codeOf(unknown.getUniqueValue()).getStatus());
}
```

另写：查询明确失败才释放预算；查询网络异常时仍为 `UNKNOWN` 且 `next_query_time` 推后；`FAILED/SUCCESS` 不会被调度再次发送；租户 B 的定时任务不会读到或推进租户 A 的订单；后台同步按钮受 `fawrs:qrcode:edit` 权限控制，导出受 `fawrs:qrcode:export` 控制。

- [ ] **Step 2: 运行测试确认失败**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=QrcodePaymentReconciliationIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: job 和支付单 Controller 尚不存在，编译或接口测试失败。

- [ ] **Step 3: 实现退避调度**

Job 使用 `@Scheduled(fixedDelay = 60_000L, initialDelay = 60_000L)` 和 `@ConditionalOnProperty`。每轮在 `TenantHelper.ignore` 下最多取 100 条：

```text
status in (PROCESSING, UNKNOWN)
and next_query_time <= now()
order by next_query_time, id
```

随后按 `tenantId` 分组并在 `TenantHelper.dynamic` 中逐单处理。每单查询前先做条件更新或使用 `query_count` 防止多实例同分钟重复查询；查询本身仍使用原 `mchBillNo`，重复查询是幂等的，因此不得为了加锁开启长数据库事务包住 HTTP。

查询间隔按已查询次数选择：第 1 次 1 分钟后、第 2 次 2 分钟、第 3 次 5 分钟、第 4 次 10 分钟、第 5 次 30 分钟，之后固定 60 分钟。每次查询都增加 `query_count`、写入 `last_query_time/next_query_time`。`SUCCESS` 调用 `markSuccess`，明确 `FAILED` 调用 `markFailed`，处理中保持原非终态，网络或回包异常置为 `UNKNOWN`。不设置“超时后自动失败并退款”的捷径。

- [ ] **Step 4: 实现后台支付单查询、同步和导出**

分页支持 `activityId/codeId/status/mchBillNo/failCode/keyword/startTime/endTime`。`keyword` 匹配溯源码、商户单号、通道单号和脱敏 external_userid；数据范围复用 Task 7 的销售上报历史条件。`sync` 只允许当前租户可见且状态为 `PROCESSING/UNKNOWN` 的订单，调用 `QrcodePaymentService.syncOrder` 后返回最新视图；`SUCCESS/FAILED` 仅查看，不重复远程发送。

导出列至少包括：企业外的当前租户不导出 `tenant_id`、溯源码、活动、商家、门店、脱敏领奖人、金额（元）、通道、发放状态、商户单号、通道单号、失败码、失败原因、查询次数、最后查询时间、创建时间、成功时间。分页和导出共用查询包装器。

`QrcodeRecordService.codeDetail` 增加按 `codeId` 查询支付单并按 ID 升序返回；即使码已退货或状态改变，也保留完整资金记录。

- [ ] **Step 5: 增加 Admin 发放记录页签**

在“运营记录”中增加“领取与发放”页签，并在码详情抽屉展示发放单。状态标签颜色固定为：

```text
SUCCESS 绿色“已发放”
FAILED  红色“发放失败”
PROCESSING 蓝色“发放中”
UNKNOWN 橙色“结果待确认”
```

`UNKNOWN` 行提供“同步结果”按钮，点击期间禁用，成功后刷新列表和详情。失败行展示失败码和原因；只有明确失败且码锁已释放时，顾客端才能重新发起，后台不提供“换单号重付”按钮。

- [ ] **Step 6: 运行测试和 Admin 构建**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=QrcodePaymentReconciliationIntegrationTest,QrcodeRecordIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false

export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
cd ../admin && npm run build:prod
```

Expected: 调度、跨租户隔离、状态推进、权限和导出测试通过；Admin 构建成功。

- [ ] **Step 7: 明确人工对账操作**

运营按活动和时间范围导出“领取与发放记录”，在微信商户平台下载同一日期的企业红包/商户账单，以 `mch_billno` 逐笔核对：

1. 系统 `SUCCESS` 且账单成功：完成。
2. 系统 `UNKNOWN/PROCESSING`：先点“同步结果”或等待定时查询，不直接重新付款。
3. 系统 `FAILED` 且账单无成功扣款：确认预算已释放；若账单实际成功，立即冻结该码并人工修正，不再次发放。
4. 账单有记录但系统无单或金额不一致：导出异常清单并停止该活动，由财务和技术联合核查。

本轮不实现账单文件自动下载和自动勾对，文档和页面均不得宣称已完成自动对账。

---

## Task 15: 顾客领奖页、活动配置和端到端异常体验

**Files:**
- Modify: `qrcode/service/QrcodeLandingService.java`
- Modify: `qrcode/service/QrcodeSkuService.java`
- Modify: `qrcode/controller/QrcodeLandingController.java`
- Modify: `qrcode/service/LandingModel.java`
- Modify: `admin/src/views/fawrs/qrcode/index.vue`
- Modify: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeClaimIntegrationTest.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeLandingStateIntegrationTest.java`

**Interfaces:**
- Consumes: Task 2 的 SKU 快照、Task 11 的加微意图/票据和 Task 12 的发放状态。
- Produces: 顾客端四种明确页面状态：`未上报`、`可加微/已加微待领取`、`发放处理中`、`已领取/不可领取`。
- Produces: 领奖页溯源字段统一为“品牌、货号、品名、颜色、尺码、厂家主条码、吊牌价、系统溯源码、商家、门店、上报时间”；活动 `trace_config` 只控制品牌、商家、门店和上报时间等可隐藏项，溯源码和安全提示始终显示。

- [ ] **Step 1: 写页面状态和禁止 Mock 降级测试**

```java
@Test
void landingStateMachineAndTraceSku() throws Exception {
    seedCode("SY0001", STATUS_UNREPORTED);
    String unreported = htmlGet("/fawrs/qrcode/r?c=SY0001&s=" + signOf("SY0001"));
    assertTrue(unreported.contains("尚未完成销售登记"));
    assertFalse(unreported.contains("添加企业微信领取"));

    reportCode("SY0001");
    String reported = htmlGet("/fawrs/qrcode/r?c=SY0001&s=" + signOf("SY0001"));
    assertTrue(reported.contains("添加企业微信"));
    assertTrue(reported.contains("货号A"));
    assertTrue(reported.contains("红色"));
    assertTrue(reported.contains("40码"));
    assertTrue(reported.contains("系统溯源码：SY0001"));

    String claimed = claimThroughMockProvider("SY0001");
    assertTrue(claimed.contains("领取成功"));
    String after = htmlGet("/fawrs/qrcode/r?c=SY0001&s=" + signOf("SY0001"));
    assertTrue(after.contains("该奖励已"));
    assertFalse(after.contains("立即领取"));
}

@Test
void weworkMisconfigurationNeverFallsBackToMock() throws Exception {
    enableWeworkWithMissingApiV2Certificate();
    String result = submitValidTicket();
    assertTrue(result.contains("配置不完整"));
    assertEquals(0, countOrdersByChannel("mock"));
}
```

另测：伪造签名显示统一异常页并写 `abnormal` 扫码记录；已领奖码再次访问显示防重复提示；非活动时间窗不创建加微意图；商品字段包含 `<script>` 时页面只显示转义文本。

- [ ] **Step 2: 运行测试确认失败**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=QrcodeLandingStateIntegrationTest,QrcodeClaimIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: 新 SKU 文案、状态分支或配置异常断言失败。

- [ ] **Step 3: 统一溯源快照和 HTML 转义**

`QrcodeSkuService` 增加 `displayOf(QrcodeUniqueCode code)`：新码读取 `batch_item_id` 对应 `product_snapshot`，历史码按 `sku_id` 或厂家条码实时查询；都不存在时返回只含 `barcode/traceCode` 的降级对象。不得根据 URL 中的 `productId/skuId` 重新指定商品。

`QrcodeLandingService.traceLines` 使用该显示对象替换旧的“防伪唯一码=条码+序号”文案，第一行始终显示 `系统溯源码：{uniqueValue}`，厂家条码单独显示为“厂家商品条码”。商家、门店和上报时间继续从 `report_order_no` 对应的 `sale_order` 读取；若当前单已退货，可从最近一次 `sale_order_qrcode` 历史读取，并标注“历史上报门店”，避免退货后溯源信息突然消失。

控制器渲染 HTML 时对所有商品、商家、门店、品牌、活动和失败原因文本进行 HTML 转义。URL 参数只用于签名校验和服务端查询，不直接拼入 HTML 或 JavaScript。

- [ ] **Step 4: 完善活动与凭证页面提示**

活动表单增加以下约束和说明：

- 固定金额、随机红包下限不得低于后端 `min-redpack-fen`，页面以元显示，提交前转换为分。
- “预算已用”改名为“预算占用”，说明包含发放中、结果未知和已成功金额；明确失败后自动释放。
- 商家范围为空表示活动适用当前企业全部商家；选择商家时，领取校验与上报数据范围分别生效。
- 领奖开始/结束时间、每用户限领和预算修改后，只影响新发起的领取，不改变已有发放单金额和商户单号。

企微凭证页明确区分：平台配置中的支付/短信/OCR/OSS 不用于本活动；红包资金、商户号、APIv2 密钥、支付应用和证书均为当前企业租户配置。`provider=wework` 时逐项显示“客户联系就绪/红包就绪/缺失项”。

- [ ] **Step 5: 明确三端入口并做移动端人工验收**

按以下入口更新页面说明和测试记录，避免把顾客领奖页误装到店员 App：

```text
企业 Admin：https://域名/ → 活码营销（发码、打印、记录、活动、凭证）
店员 H5：https://域名/h5/ → 扫溯源码上报销售
顾客领奖页：https://域名/fawrs/qrcode/r?c=...&s=...（服务端 HTML，不是 /h5/ 页面）
企微欢迎语：https://域名/fawrs/qrcode/claim/ticket?token=...
```

在 375×667 和常见微信内置浏览器尺寸检查：二维码清晰、按钮不被键盘遮挡、长货号不撑破布局、处理中页面重复点击不会提交多单。真实企微和真实红包验收放在公网测试环境，使用一个测试 external_userid 和经批准的最小 100 分红包；未获得明确付款许可前只验证到“加微、票据、配置缺失提示”，不得真实转账。

---

## Task 16: 全量验证、OEM 种子、文档和上线迁移

**Files:**
- Modify: `docs/PRD.md`
- Modify: `docs/API.md`
- Modify: `docs/DATA-DICTIONARY.md`
- Modify: `docs/DEV-ENV.md`
- Modify: `docs/DEPLOY.md`
- Modify: `docs/WECHAT-COM-MAPPING.md`
- Modify: `docs/CREDENTIALS.md`
- Regenerate: `server/script/sql/fawrs/fawrs-oem-seed.sql`

**Interfaces:**
- Consumes: Task 1–15 的全部迁移、接口、页面和配置。
- Produces: 可部署的后端 jar、Admin `dist`、店员 H5/微信小程序构建产物，以及空库 OEM 种子和存量库升级说明。

- [ ] **Step 1: 运行后端全量测试**

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false
```

Expected: 全部测试通过，Maven 输出实际测试数和失败数；若存在与本次无关的既有失败，必须单独列出失败用例、最近变更证据和是否影响本链路，不能写成“全部通过”。

- [ ] **Step 2: 运行前端类型检查和生产构建**

```bash
export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
cd admin
npm run build:prod
cd ../app
npm run type-check
npm run build:h5
npm run build:mp-weixin
test -f dist/build/h5/index.html
test -f dist/build/mp-weixin/app.json
grep -o 'src="[^"]*"' dist/build/h5/index.html | head -5
```

Expected: Admin 构建成功；App 类型检查和两个平台构建成功；H5 资源以 `/h5/` 开头，不得回滚 `app/vite.config.ts`。

- [ ] **Step 3: 重新生成最终 OEM 种子**

确认本机 MySQL 可启动且 V1–V29 可连续执行后运行：

```bash
MYSQL_BIN=/usr/local/mysql/bin/mysql \
MYSQLDUMP=/usr/local/mysql/bin/mysqldump \
MYSQL_PASS=133301 \
deploy/gen-oem-seed.sh
```

Expected: 生成脚本执行到 V29，OEM 种子包含 `qrcode_batch_item`、`qrcode_print_template`、`qrcode_add_intent`、`qrcode_payment_order` 和新权限。不得手工编辑 `fawrs-oem-seed.sql`；如果生成失败，修复迁移后重跑脚本。

- [ ] **Step 4: 更新文档**

`docs/PRD.md` 和 `docs/DATA-DICTIONARY.md` 改写旧“条码+序号=唯一码”定义，明确系统溯源码全局发号、SKU 归属、厂家条码/唯一码仅用于识别、外部 POS 边界、单列标签、状态机和支付单状态。`docs/API.md` 增加本计划所有管理端、匿名端和回调端点及权限。

`docs/DEV-ENV.md` 删除“wework 异常自动降级 Mock”的旧说明，改为只有显式 `provider=mock` 才模拟；补充本地 HTTPS/回调桩、测试库迁移和定时任务开关。`docs/WECHAT-COM-MAPPING.md` 用真实接口路径、字段、签名、`state`、openid 转换、原商户单号查询和错误分类替换旧的待确认猜测。`docs/CREDENTIALS.md` 区分平台级与租户级材料，并注明 PKCS12 证书只加密存数据库、不提交仓库。

`docs/DEPLOY.md` 增加以下生产检查：

```text
fawrs.integration.qrcode.claim-base-url=https://fawrs.lanaoboxiang.com/fawrs/qrcode/r
fawrs.integration.qrcode.secret-key=<稳定且至少32字节的随机串，不能随版本变化>
fawrs.integration.qrcode.wework-api-base=https://qyapi.weixin.qq.com
fawrs.integration.qrcode.pay-api-base=https://api.mch.weixin.qq.com
fawrs.qrcode.payment-query-enabled=true
```

生产环境变量名按 Spring Boot relaxed binding 映射为 `FAWRS_INTEGRATION_QRCODE_CLAIM_BASE_URL`、`FAWRS_INTEGRATION_QRCODE_SECRET_KEY` 等；已在 `/opt/fawrs/.env` 配置的值不要重复定义。修改 `secret-key` 会影响库中密钥加密，变更前必须备份并按既有密钥轮换流程处理。

- [ ] **Step 5: 编写存量 RDS 升级顺序和回滚边界**

在部署记录中固定按以下顺序执行，不使用 OEM 空库种子覆盖生产库：

```bash
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < server/script/sql/fawrs/V27__fawrs_trace_sku_print.sql
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < server/script/sql/fawrs/V28__fawrs_qrcode_record_index.sql
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < server/script/sql/fawrs/V29__fawrs_wework_redpack_order.sql
```

执行前确认 RDS 自动备份/快照可用，并记录当前 jar 和前端发布包版本。V27–V29 包含 `ALTER TABLE`，大表需在低峰执行并评估锁表时间；若中途失败，停止应用发布，根据具体错误修复，不能重复执行已成功的 `ADD COLUMN/ADD KEY`。回滚应用代码前保留新表和新列，旧版本代码可忽略它们；不要在有发放单和资金记录时直接删除 V29 表。

- [ ] **Step 6: 上线后冒烟与真实资金验收**

部署后依次验证：

1. 平台管理员和企业管理员可登录，企业默认角色包含发码、记录和导出权限。
2. 导入两个 SKU，各生成 2 枚码，下载码值和 QR ZIP，打印一张 `40×30mm` 标签。
3. 店员 H5 扫溯源码提交一件，重复扫描被拦截；后台码详情出现上报单、门店和扫码记录。
4. 顾客打开 `/fawrs/qrcode/r`，能看到 SKU、商家/门店和首次查询提示；未上报码不能进入加微领奖。
5. 测试企业微信添加后收到欢迎语和签名票据；票据篡改、伪造 state、重复回调均不能新增绑定或重复领奖。
6. 显式 Mock 活动可验证成功/失败/未知页面；切到 wework 但材料不全时必须报配置错误，不能显示 Mock 成功。
7. 经负责人书面确认后，用最小金额完成一笔真实红包和一笔查询；核对商户平台账单、`mch_billno`、预算占用和码状态。真实资金测试不得自动化重复执行。

- [ ] **Step 7: 最终工作区检查**

```bash
git diff --check
git status --short
```

Expected: 无空白错误；所有预期源码、测试、迁移、文档和生成物均已列出；没有提交证书、APIv2 密钥、明文 secret、`.env`、真实顾客信息或本地临时文件。除非用户另行明确要求，不执行 `git commit`、`git push` 或创建分支。

---

## 附：规格覆盖自检

| 规格章节 | 覆盖任务 | 验证证据 |
|---|---|---|
| §1 外部 POS 与销售上报边界 | Task 3、6、16 | SKU 上报测试、PRD/API 文案和人工验收 |
| §2 全局唯一溯源码与旧字段兼容 | Task 1、2、6 | 跨租户/并发/扩位测试、旧链接回归 |
| §3 商品 Excel、SKU 发码、旧导入 | Task 1、2、6 | 商品导入基线、SKU 快照和旧条码导入测试 |
| §4 `c+s` 验签与全局定位租户 | Task 3、6、11、15 | 伪造签名、旧 URL 和篡改票据测试 |
| §5 扫码不改状态、提交才上报、退货回滚 | Task 3、6、12 | 重复上报、跨 SKU、退货与资金锁测试 |
| §6 单列标签、模板和批量打印 | Task 4、5、6 | 页面尺寸、2000 枚上限、租户隔离和构建 |
| §7 码/扫码/领取记录、详情、导出和数据范围 | Task 7、8、9、14 | 受限子账号、跨租户、导出权限和时间线测试 |
| §8 临时联系我、state 绑定、欢迎语票据 | Task 10、11、15 | 加密回调、重复事件、伪造 state、票据测试 |
| §9 openid 转换、真实红包、预算与未知单 | Task 10、12、13、14 | 并发领取、预算、状态转换、签名/HTTP 桩和原单查询 |
| §10 平台/租户配置归属与 V27–V29 | Task 1、10、16 | 脱敏配置、迁移顺序、OEM 种子和部署文档 |
| §11 全量测试、三端构建和文档 | Task 6、9、14、16 | Maven 实际测试数、Admin/App 构建和文档更新 |
| §12 非目标 | Task 6、14、15、16 | 明确不做 POS、A4 多列、单件厂家码绑定和自动账单勾对 |

自检结论：规格中的运营闭环均有对应任务；逐码退货时间线因现有退货明细没有 code 外键而明确不做猜测，自动渠道账单勾对按规格保持非目标。计划中没有待定占位或省略实现的表述；`skuId/traceCodes/claimInflightNo/mchBillNo/paymentOrders` 等命名已在相邻任务的 Interfaces 中对齐。


