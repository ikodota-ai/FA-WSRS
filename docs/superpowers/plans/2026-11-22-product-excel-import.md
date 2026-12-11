# 商品 Excel 新增导入 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在企业后台交付固定 14 列模板和仅新增商品的 Excel 导入，支持多 SKU、多条码、行号错误与分组部分成功。

**Architecture:** 新增独立 `ProductImportService`，负责 Excel 行读取、归组、校验和按 SKU 分组事务写入；现有 `ProductService` 只调整品牌+货号唯一性，不让导入复用其全量替换逻辑。`ProductController` 提供模板和上传接口，Admin 商品页提供上传与结果弹窗。

**Tech Stack:** Java 17、Spring Boot 3、MyBatis-Plus、FastExcel、Apache POI、MySQL 5.7、JUnit 5、MockMvc、Vue 3、TypeScript、Element Plus。

## Global Constraints

- 仅导入全新商品，不修改已有商品，不向已有商品追加 SKU 或条码。
- 模板固定为：品牌、货号、品名、颜色、尺码、条码、吊牌价、大类、小类、年份、季节、系列、波段、面料。
- 前六列必填；不做租户级模板配置，不生成或解析条码。
- 商品身份键为 `tenant_id + brand + code`；SKU 再叠加颜色和尺码；条码在租户内唯一。
- 同 SKU 分组原子写入，合法分组不受其他失败分组影响。
- MySQL 5.7 兼容；SQL 文件和连接均使用 `utf8mb4`。
- 文件修改使用 `apply_patch`；Maven 测试必须带 `-DskipTests=false`。
- 保留工作区已有 `app/vite.config.ts` H5 `base=/h5/` 修复，不覆盖、不回滚。
- 不执行 `git commit` 或 `git push`，除非用户另行明确要求。

---

## File Map

- `V26__fawrs_product_excel_import.sql`：商品扩展字段和品牌+货号唯一键。
- `ProductImportRow`：Excel 列与实际行号，不承担业务校验。
- `ProductImportResult`：结构化计数和行错误。
- `ProductImportService`：模板生成、Excel 读取、归组校验、分组事务。
- `ProductImportIntegrationTest`：真实 MySQL、真实登录和真实 Excel 的端到端测试。
- `ProductController` / `product.ts` / `index.vue`：接口与页面接线。
- `fawrs-oem-seed.sql`：由生成脚本重建，不手工修改。

### Task 1: 品牌+货号身份键与商品扩展字段

**Files:**
- Create: `server/script/sql/fawrs/V26__fawrs_product_excel_import.sql`
- Create: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/ProductImportIntegrationTest.java`
- Create: `server/ruoyi-admin/src/test/resources/sql/fawrs-product-seed.sql`
- Create: `server/ruoyi-admin/src/test/resources/sql/fawrs-product-clean.sql`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/masterdata/domain/Product.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/masterdata/dto/ProductSaveBody.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/masterdata/service/ProductService.java`

**Interfaces:**
- Produces: `Product.subcategory/series/wave` 及对应 Lombok getter/setter。
- Produces: `ProductSaveBody.subcategory/series/wave`。
- Produces: 测试工具 `login(tenantId, username, password)`、`saveProduct(token, json)`、`readJson(result)`，供后续任务复用。

- [ ] **Step 1: 写同货号不同品牌及扩展字段的失败集成测试**

测试先通过现有 `POST /fawrs/product` 创建同租户、同货号、不同品牌的两个商品，并断言扩展字段详情可读取：

```java
@Test
void sameCodeCanExistUnderDifferentBrandsAndExtensionsRoundTrip() throws Exception {
    String token = login("100001", "csa", "123456");
    JsonNode first = saveProduct(token, productJson("品牌A", "KX-BRAND", "商品A", "大类A", "小类A", "系列A", "波段A"));
    JsonNode second = saveProduct(token, productJson("品牌B", "KX-BRAND", "商品B", "大类B", "小类B", "系列B", "波段B"));
    assertEquals(200, first.get("code").asInt(), first.toString());
    assertEquals(200, second.get("code").asInt(), second.toString());

    JsonNode detail = call(token, "GET", "/fawrs/product/" + second.at("/data").asLong(), null);
    assertEquals("小类B", detail.at("/data/product/subcategory").asText());
    assertEquals("系列B", detail.at("/data/product/series").asText());
    assertEquals("波段B", detail.at("/data/product/wave").asText());
}
```

`productJson` 生成一个颜色、一个尺码、一个条码的合法请求；种子提供租户 `100001/100002` 和无商品菜单用户 `itproduct`，清理脚本只删除本测试创建的商品及受限账号。

- [ ] **Step 2: 运行测试并确认因唯一键和缺失字段失败**

Run:

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=ProductImportIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: 第二条商品保存返回“货号已存在”，扩展字段也无法从详情读取；不能先修改实现让测试变绿。

- [ ] **Step 3: 添加 V26 并迁移开发、测试数据库**

迁移核心 SQL：

```sql
alter table product
    add column subcategory varchar(64) not null default '' comment '小类' after category,
    add column series varchar(64) not null default '' comment '系列' after season,
    add column wave varchar(64) not null default '' comment '波段' after series;

update product set brand = '' where brand is null;
alter table product modify column brand varchar(64) not null default '' comment '品牌';
alter table product drop index uk_product_tenant_code,
    add unique key uk_product_tenant_brand_code (tenant_id, brand, code);
```

Apply:

```bash
mysql --default-character-set=utf8mb4 -uroot -p133301 fawrs_test \
  < server/script/sql/fawrs/V26__fawrs_product_excel_import.sql
mysql --default-character-set=utf8mb4 -uroot -p133301 fawrs \
  < server/script/sql/fawrs/V26__fawrs_product_excel_import.sql
```

- [ ] **Step 4: 实现实体映射与品牌唯一性校验**

在 `Product` 和 `ProductSaveBody` 增加三个字符串字段；`ProductService.save` 与手工保存一样赋值。唯一性查询必须同时包含品牌：

```java
private void checkCodeUnique(String code, String brand, Long excludeId) {
    Long count = productMapper.selectCount(new LambdaQueryWrapper<Product>()
        .eq(Product::getCode, code)
        .eq(Product::getBrand, StringUtils.trimToEmpty(brand))
        .ne(excludeId != null, Product::getId, excludeId));
    if (count > 0) {
        throw new ServiceException("该品牌下货号已存在：" + code);
    }
}
```

调用点在设置 `product.brand` 后执行；保存时品牌统一 `trimToEmpty`，避免 Java 空值和数据库空字符串产生不同语义。

- [ ] **Step 5: 重跑 Task 1 测试并检查迁移结构**

Run: 同 Step 2，并执行：

```bash
mysql -uroot -p133301 fawrs_test -e \
  "show columns from product; show index from product;"
```

Expected: 测试通过；三个字段存在；唯一键只包含 `tenant_id, brand, code`。

### Task 2: 固定模板与保留真实行号的 Excel 读取

**Files:**
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/masterdata/dto/ProductImportRow.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/masterdata/dto/ProductImportResult.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/masterdata/service/ProductImportService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/masterdata/controller/ProductController.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/ProductImportIntegrationTest.java`

**Interfaces:**
- Produces: `ProductImportService.downloadTemplate(OutputStream outputStream)`。
- Produces: `ProductImportService.importExcel(InputStream inputStream)`，返回 `ProductImportResult`。
- Produces: `ProductImportRow.rowNumber`，第一行表头，第一条数据行号为 2。
- Produces: `ProductImportResult(total, success, failure, skipped, errors)`；错误项包含 `rowNumber/barcode/message`。

- [ ] **Step 1: 写模板 14 列和空文件失败的测试**

```java
@Test
void templateHasFixedFourteenColumnsAndRejectsEmptyWorkbook() throws Exception {
    String token = login("100001", "csa", "123456");
    MvcResult response = mockMvc.perform(get("/fawrs/product/import/template")
            .header("clientid", ADMIN_CLIENT_ID).header("Authorization", "Bearer " + token))
        .andExpect(status().isOk()).andReturn();
    try (Workbook workbook = WorkbookFactory.create(
            new ByteArrayInputStream(response.getResponse().getContentAsByteArray()))) {
        Row header = workbook.getSheetAt(0).getRow(0);
        assertEquals(14, header.getLastCellNum());
        assertEquals("品牌", header.getCell(0).getStringCellValue());
        assertEquals("条码", header.getCell(5).getStringCellValue());
        assertEquals("面料", header.getCell(13).getStringCellValue());
    }
    JsonNode empty = importExcel(token, buildExcel(List.of()));
    assertNotEquals(200, empty.get("code").asInt());
}
```

- [ ] **Step 2: 运行测试并确认接口 404**

Run: Task 1 Step 2 的定向命令。

Expected: 模板请求 404，测试未进入业务导入实现。

- [ ] **Step 3: 定义 Excel DTO 和结果 DTO**

`ProductImportRow` 全部使用字符串接收 Excel 值，避免吊牌价、年份、长条码被提前格式化：

```java
@Data
public class ProductImportRow {
    @ExcelProperty("品牌") private String brand;
    @ExcelProperty("货号") private String code;
    @ExcelProperty("品名") private String name;
    @ExcelProperty("颜色") private String colorName;
    @ExcelProperty("尺码") private String sizeName;
    @ExcelProperty("条码") private String barcode;
    @ExcelProperty("吊牌价") private String retailPrice;
    @ExcelProperty("大类") private String category;
    @ExcelProperty("小类") private String subcategory;
    @ExcelProperty("年份") private String year;
    @ExcelProperty("季节") private String season;
    @ExcelProperty("系列") private String series;
    @ExcelProperty("波段") private String wave;
    @ExcelProperty("面料") private String fabric;
    @ExcelIgnore private int rowNumber;
}
```

结果 DTO 使用普通字段、构造函数和 getter；`errors` 始终初始化为空列表，禁止返回 `null`。

- [ ] **Step 4: 用 POI 生成文本条码列模板并接控制器**

`downloadTemplate` 创建单个 `商品导入` sheet，按规格顺序写 14 个表头，对索引 5 的条码列设置文本样式：

```java
CellStyle textStyle = workbook.createCellStyle();
textStyle.setDataFormat(workbook.createDataFormat().getFormat("@"));
sheet.setDefaultColumnStyle(5, textStyle);
sheet.setColumnWidth(5, 22 * 256);
workbook.write(outputStream);
```

控制器添加：

```java
@GetMapping("/import/template")
public void importTemplate(HttpServletResponse response) throws IOException {
    response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    response.setHeader("Content-Disposition", "attachment; filename=product-import-template.xlsx");
    importService.downloadTemplate(response.getOutputStream());
}

@PostMapping("/import")
public R<ProductImportResult> importProducts(@RequestPart("file") MultipartFile file) throws IOException {
    if (file == null || file.isEmpty()) {
        return R.fail("请上传 Excel 文件");
    }
    return R.ok("导入完成", importService.importExcel(file.getInputStream()));
}
```

`importExcel` 用 `FastExcel.read` 和 `AnalysisEventListener`，在 `invoke` 中执行：

```java
row.setRowNumber(context.readRowHolder().getRowIndex() + 1);
rows.add(row);
```

空数据列表直接抛出 `ServiceException("Excel 中没有商品数据")`；本任务其余行先进入下一任务实现的 `importRows`。

- [ ] **Step 5: 重跑模板测试**

Expected: 14 列表头通过；空工作簿返回业务错误；真实数据行号从 2 开始。

### Task 3: 新商品、多 SKU 与多条码分组写入

**Files:**
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/masterdata/service/ProductImportService.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/ProductImportIntegrationTest.java`

**Interfaces:**
- Consumes: `ProductImportRow` 和 `ProductImportResult`。
- Produces: `importRows(List<ProductImportRow> rows)` 私有业务入口；按 `ProductKey`、`SkuKey` 私有 record 归组。
- Produces: 每个 SKU 分组由 `TransactionTemplate` 独立执行，创建商品、SKU 和条码。

- [ ] **Step 1: 写多商品、多 SKU、多条码成功测试**

构造四行：商品 A 的黑色 40 码两个不同条码、黑色 41 码一个条码；商品 B 一个条码。断言：

```java
assertEquals(200, result.get("code").asInt(), result.toString());
assertEquals(4, result.at("/data/total").asInt());
assertEquals(4, result.at("/data/success").asInt());
assertEquals(0, result.at("/data/failure").asInt());
assertEquals(2, productCount("100001"));
assertEquals(3, skuCount("100001"));
assertEquals(4, barcodeCount("100001"));

JsonNode detail = call(token, "GET", "/fawrs/product/" + productAId, null);
assertEquals("excel", detail.at("/data/product/source").asText());
assertEquals("小类A", detail.at("/data/product/subcategory").asText());
assertEquals(2, primaryBarcodeCount(productAId));
assertEquals(1, nonPrimaryBarcodeCount(productAId));
```

商品 A 的两个 SKU 各一条 `is_primary=1`；黑色 40 码的第二个条码为 `is_primary=0`。另按 SKU ID 查询黑色 40 码，断言它同时具有一条主条码和一条非主条码。

- [ ] **Step 2: 运行测试并确认没有数据写入**

Expected: 接口存在但 `importRows` 尚未实现，结果业务失败或计数为 0；数据库计数断言失败。

- [ ] **Step 3: 实现归组与事务写入**

使用 `LinkedHashMap` 保持 Excel 顺序，私有 record 定义为：

```java
private record ProductKey(String brand, String code) {}
private record SkuKey(ProductKey product, String color, String size) {}
```

所有键先 trim。每个合法 SKU 分组执行：

```java
Product product = transactionTemplate.execute(status -> {
    Product current = createdProducts.get(group.productKey());
    if (current == null) {
        current = insertProduct(group);
    }
    ProductSku sku = insertSku(current, group);
    insertBarcodes(sku, group);
    return current;
});
createdProducts.putIfAbsent(group.productKey(), product);
```

`createdProducts` 只在事务成功后更新，避免回滚后的商品 ID 污染后续分组。SKU 的颜色编码=颜色名称、尺码编码=尺码名称；首条码 `is_primary=1`，其余为 `0`。吊牌价空白保存 `0.00`，可选项保存 trim 后的空字符串。

- [ ] **Step 4: 运行成功路径测试及扫码解析回归**

Run:

```bash
cd server
mvn -P dev -pl ruoyi-admin -am test -DskipTests=false \
  -Dtest=ProductImportIntegrationTest,SaleFlowIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: 新导入计数、字段和主条码断言通过；既有按条码销售流程不回归。

### Task 4: 校验、冲突、跳过与部分成功

**Files:**
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/masterdata/service/ProductImportService.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/ProductImportIntegrationTest.java`

**Interfaces:**
- Consumes: Task 3 的 `ProductKey/SkuKey` 和分组事务。
- Produces: 每行最终状态 `SUCCESS/FAILURE/SKIPPED`，并保证 `total=success+failure+skipped`。

- [ ] **Step 1: 一次写一个失败测试并执行红绿循环**

按以下顺序逐项添加独立测试，不在实现后一次性补测试：

1. `missingRequiredFieldReportsActualExcelRow`：六个必填字段分别缺失，错误行号与单元格一致。
2. `invalidPriceAndOverlongTextAreRejected`：负数、三位小数、超长条码不写入。
3. `existingProductIsNeverOverwrittenOrExtended`：已有同品牌货号，即使新颜色也全部失败，原详情不变。
4. `sameCodeUnderDifferentBrandAndTenantAreIsolated`：不同品牌可导入；企业 B 可使用企业 A 的条码，企业 A 不因此可见企业 B 商品。
5. `existingBarcodeRollsBackOnlyItsSkuGroup`：合法 SKU 与冲突 SKU 同文件，合法组提交、冲突组无残留。
6. `crossSkuDuplicateBarcodeRejectsAffectedGroups`：文件内同码跨 SKU，相关组失败。
7. `inconsistentProductAttributesRejectWholeProduct`：同品牌货号不同品名或可选资料，所有行失败。
8. `exactDuplicateRowsAreSkipped`：同 SKU 完全重复行只导入第一行，第二行 `skipped=1`。
9. `restrictedUserCannotUseTemplateOrImport`：`itproduct` 无商品菜单，两个接口均被权限拦截。

每个测试先运行并确认失败原因对应当前缺失规则，再添加最小实现。核心失败标记方法统一为：

```java
private void failGroup(RowGroup group, String message) {
    for (RowState row : group.activeRows()) {
        row.fail(message);
    }
}
```

具体行校验失败时保留该行的准确原因，同组其他行使用 `同 SKU 第 X 行校验失败，本组未导入`。重复行只标记 `SKIPPED`，不得同时计入失败。

- [ ] **Step 2: 实现数据库预检和唯一键异常兜底**

一次性查询本文件涉及的商品键和条码，避免逐行 N+1 查询。发现已有商品时该商品全部行失败；发现条码冲突时涉及组失败。事务写入捕获 `DuplicateKeyException`，回滚当前组并标记失败，其他组继续。

数据库预检必须显式带 `tenantId`，实体插入也设置同一 `tenantId`；不得通过平台账号切换租户的方式绕过隔离。

- [ ] **Step 3: 运行完整 ProductImportIntegrationTest**

Run: Task 1 Step 2 命令。

Expected: 所有导入测试通过；每项计数满足等式；每个失败数据库断言都证明没有部分残留。

### Task 5: Admin 模板下载、上传和结果弹窗

**Files:**
- Modify: `admin/src/api/fawrs/types.ts`
- Modify: `admin/src/api/fawrs/product.ts`
- Modify: `admin/src/views/fawrs/product/index.vue`

**Interfaces:**
- Produces: `importProduct(file: File): AxiosPromise<ProductImportResult>`，使用 `multipart/form-data`。
- Consumes: 后端 `total/success/failure/skipped/errors`。

- [ ] **Step 1: 扩展类型和 API**

```ts
export interface ProductImportError {
  rowNumber: number;
  barcode?: string;
  message: string;
}

export interface ProductImportResult {
  total: number;
  success: number;
  failure: number;
  skipped: number;
  errors: ProductImportError[];
}
```

`ProductVO`、`ProductForm` 同步增加 `subcategory/series/wave`。上传请求使用 `FormData.append('file', file)`，不要手工固定 `Content-Type` 边界。

- [ ] **Step 2: 添加模板、导入和新增字段界面**

按钮放在“新建商品”旁：

```vue
<el-button icon="Download" @click="downloadTemplate">下载模板</el-button>
<el-button type="primary" plain icon="Upload" @click="openImport">新增导入</el-button>
```

模板下载沿用 `proxy.download('fawrs/product/import/template', {}, '商品导入模板.xlsx')`。上传弹窗复用活码页的单文件模式，但提示“仅导入全新商品；已有商品请编辑维护；条码按文本填写”，不出现修改导入选项。

结果弹窗展示四个统计值和 `el-table` 错误列表，列包括行号、条码、原因；`failure=0` 时显示成功提示。上传完成无论部分失败与否都调用 `getList()`。商品表单新增大类、小类、系列、波段输入项，保留原有性别、供应商等手工字段。

- [ ] **Step 3: 构建并检查类型**

Run:

```bash
export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
cd admin
npm run build:prod
```

Expected: 退出码 0，无 TypeScript/Vue 编译错误。

### Task 6: OEM 种子、文档与全量回归

**Files:**
- Modify: `server/script/sql/fawrs/fawrs-oem-seed.sql`（仅脚本生成）
- Modify: `docs/DEV-ENV.md`
- Modify: `docs/API.md`
- Modify: `docs/DATA-DICTIONARY.md`
- Verify: `app/vite.config.ts`

**Interfaces:**
- Consumes: V26 和所有前述接口。
- Produces: 新部署与迁移部署一致的商品表结构及操作文档。

- [ ] **Step 1: 重新生成 OEM 种子**

Run:

```bash
deploy/gen-oem-seed.sh
```

Expected: 生成日志包含 V26；输出包含 `subcategory/series/wave` 和 `uk_product_tenant_brand_code`；临时库被清理。禁止手工编辑生成物。

- [ ] **Step 2: 更新开发与接口文档**

记录 V26 已应用于 `fawrs/fawrs_test`、模板字段、两个接口、仅新增限制、部分成功语义和测试命令。数据字典补充三个字段与品牌+货号唯一键，不修改与本功能无关的历史记录。

- [ ] **Step 3: 运行后端全量回归**

Run:

```bash
cd server
mvn -P dev test -DskipTests=false
```

Expected: 退出码 0；记录 business、demo-erp、admin 各自测试数，任何失败都先区分本功能回归与既有环境问题，不隐瞒。

- [ ] **Step 4: 构建全部前端并验证差异**

Run:

```bash
export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
cd admin && npm run build:prod
cd ../app && npm run build:h5 && npm run build:mp-weixin
cd ..
git diff --check
git status --short
```

Expected: 三个构建退出码 0；`app/dist/build/h5/index.html` 静态路径仍以 `/h5/` 开头；`app/vite.config.ts` 的既有修改仍在；无空白错误。

- [ ] **Step 5: 按规格逐项验收**

对照 `docs/superpowers/specs/2026-11-22-product-excel-import-design.md` 检查：固定 14 列、仅新增、多 SKU、多条码、品牌隔离、租户隔离、行号错误、分组回滚、计数等式、权限、OEM 和文档。只有每项都有测试或构建证据时才报告完成；未执行的真实浏览器手工上传明确列为待用户冒烟。
