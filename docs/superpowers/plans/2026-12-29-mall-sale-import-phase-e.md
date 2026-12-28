# 商城销售补报 Phase E Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让企业后台通过 Excel 将第三方商城售出的溯源码补报为销售单，并复用现有商品快照、码状态机、退货、风控、定位与佣金链路。

**Architecture:** V40 增加平台级企业商城 `mch_id`、店员商城分销员 ID、销售单外部来源字段和导入批次/错误表。导入服务先解析并整批校验，再在单个数据库事务中按外部订单调用现有 `SaleService`；同外部单号同内容幂等返回，不同内容拒绝。无店员订单允许人工指定门店且不产生默认业绩店员。

**Tech Stack:** Java 17、Spring Boot 3、MyBatis-Plus、MySQL 5.7、FastExcel、Vue 3/Element Plus、JUnit 5/Mockito。

## Global Constraints

- 不直连商城数据库，不实现商城实时订单/退货 API；本阶段只有手工 Excel 补报。
- 商城 `mch_id` 是平台级企业映射，保存在 `sys_tenant.mall_mch_id`；租户管理员不能修改。
- 店员 `mall_distribution_id` 用于归属解析；一个租户内重复映射必须拒绝。
- Excel 一行一枚溯源码；同一外部订单可包含多行，但只能有一个门店、一个归属店员和一个销售时间。
- 整批任一行校验失败时不创建销售单、不扣计费、不翻转溯源码；批次和错误行必须保留。
- 相同 `tenant_id + external_mch_id + external_order_no + external_payload_hash` 重复导入返回原单；同单号不同内容必须拒绝。
- 无店员时必须填写门店编码，`claim_salesperson_id` 与佣金归属为空；不得退回选择“默认店员”。
- 有店员时以店员所属门店为准；同时填写的门店编码不一致则拒绝。
- 不修改 V1–V39 已执行迁移；V40 必须兼容 MySQL 5.7 和空库 OEM 种子。
- 金额、商品、SKU、吊牌价继续从现有商品与码快照解析，不信任 Excel 中的价格或商品字段。
- 不提交无关的既有未跟踪文档和支付 PDF。

---

### Task 1: V40 数据结构、平台映射与店员映射

**Files:**
- Create: `server/script/sql/fawrs/V40__mall_sale_import.sql`
- Create: `deploy/mall-sale-v40-preflight.sql`
- Modify: `server/ruoyi-modules/ruoyi-system/src/main/java/org/dromara/system/domain/SysTenant.java`
- Modify: `server/ruoyi-modules/ruoyi-system/src/main/java/org/dromara/system/domain/bo/SysTenantBo.java`
- Modify: `server/ruoyi-modules/ruoyi-system/src/main/java/org/dromara/system/domain/vo/SysTenantVo.java`
- Modify: `admin/src/views/system/tenant/index.vue`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/org/domain/Salesperson.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/org/service/SalespersonService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/org/controller/SalespersonController.java`
- Modify: `admin/src/api/fawrs/types.ts`
- Modify: `admin/src/api/fawrs/store.ts`
- Modify: `admin/src/views/fawrs/store/index.vue`

**Interfaces:**
- Produces: `SysTenant.mallMchId`、`Salesperson.mallDistributionId`。
- Produces: `SalespersonService.updateMallDistribution(tenantId, id, storeId, rawDistributionId)`。
- Produces: 菜单按钮 `900501` / `fawrs:mallSale:import`。

- [x] 先写预检 SQL：检查五个销售单字段、两个映射字段、两张导入表和菜单 `900501`，预期不存在。
- [x] V40 为 `sale_order` 增加 `external_order_no varchar(80)`、`external_mch_id varchar(32)`、`external_payload_hash char(64)`、`import_batch_id bigint`、`report_channel varchar(16)`、`external_sale_time datetime`，并增加唯一键 `uk_order_external(tenant_id,external_mch_id,external_order_no)` 和批次索引。
- [x] 创建 `sale_import_batch` 与 `sale_import_error`，保存文件名、操作人、状态、行数、订单数、重复数、错误信息和行号；错误表保存外部单号、码值与原因。
- [x] 为 `sys_tenant` 和 `salesperson` 增加映射列；`salesperson` 增加可空唯一键 `uk_sp_mall_distribution(tenant_id,mall_distribution_id)`。
- [x] 在销售查询菜单 `9005` 下增加“商城补报”按钮 `900501`，同步套餐 `900001` 和各企业 `admin` 角色。
- [x] 平台企业新增/编辑表单增加“商城 mch_id”，明确仅平台维护；店员资料弹窗增加“商城分销员 ID”，保存时校验长度和唯一性。
- [x] 在一次性 MySQL 5.7 临时库完整执行 V1–V40，并验证列、索引和菜单；重新生成 OEM 种子。

### Task 2: 管理端 Actor 与外部销售选项

**Files:**
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/service/SaleSubmitOptions.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/dto/SaleSubmitBody.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/service/SaleReportContextResolver.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/service/SaleService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeReportService.java`
- Test: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/sales/SaleReportContextResolverTest.java`
- Test: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/sales/SaleServiceImportOptionsTest.java`

**Interfaces:**
- Produces: `SaleSubmitOptions.manualMall(Long batchId, String mchId, String orderNo, String payloadHash, LocalDateTime saleTime)`。
- Produces: `SaleService.submit(StoreLoginUser actor, SaleSubmitBody body, SaleSubmitOptions options)`。
- Consumes: 现有 `SaleReportContextResolver.resolve(...)` 签名保持不变。

- [x] 增加失败测试：`admin` actor 可指定任意当前租户门店；指定店员时必须属于该门店，未指定时归属为空。
- [x] 增加失败测试：`allowEmptySalespersons=true` 且未传店员时不选择默认店员；普通门店上报仍保持原默认逻辑。
- [x] 增加订单字段测试：商城来源、`MANUAL`、外部单号、`mch_id`、hash、批次和外部销售时间写入 `SaleOrder`，`bizDate` 取外部销售日期。
- [x] 让 `SaleReportContextResolver` 将 `admin` 视为“可指定门店的管理端操作者”，但不跳过租户、门店状态和店员归属校验。
- [x] 将 `QrcodeReportService` 操作人记录改为兼容 `admin`：操作类型 `admin`、操作 ID 为系统用户 ID、名称为管理端操作人。
- [x] 普通 `submit(user,body)` 委托 `SaleSubmitOptions.normal()`，确保既有扫码/OCR 行为不变。
- [x] 运行销售、扫码、退货和佣金定向测试。

### Task 3: Excel 解析、整批校验和幂等导入

**Files:**
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/dto/MallSaleImportRow.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/dto/MallSaleImportResult.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/domain/SaleImportBatch.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/domain/SaleImportError.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/mapper/SaleImportBatchMapper.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/mapper/SaleImportErrorMapper.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/service/MallSaleCodeParser.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/service/MallSalePayloadHasher.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/service/MallSaleImportValidator.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/service/MallSaleImportService.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/service/MallSaleOrderWriter.java`
- Test: `MallSaleCodeParserTest.java`、`MallSalePayloadHasherTest.java`、`MallSaleImportValidatorTest.java`

**Interfaces:**
- Produces: `MallSaleCodeParser.ParsedCode parse(String raw)`，其中包含 `value`、`sign`。
- Produces: `MallSalePayloadHasher.hash(List<MallSaleImportRow> rows)`。
- Produces: `MallSaleImportService.importExcel(InputStream, String)` 与 `downloadTemplate(OutputStream)`。
- Produces: `MallSaleOrderWriter.write(String tenantId, Long batchId, List<OrderGroup> groups)`。

- [x] 先写解析测试：纯码值、完整溯源 URL、URL 编码参数、缺失 `c`、畸形 URL 均有明确结果。
- [x] 写 hash 测试：行顺序变化 hash 相同；码值、外部单号、门店、店员、销售时间或备注变化 hash 改变。
- [x] 写校验测试：缺外部单号/码值、重复码、未知码、跨租户码、非法签名、已上报/已领奖码、店员与门店冲突、无店员缺门店、同单多门店/多店员/多销售时间、外部单号 hash 冲突。
- [x] 校验时先按外部单号查已有订单：同 hash 标记重复并跳过码状态检查；不同 hash 整批拒绝。
- [x] 店员解析顺序为“数字 ID → 商城分销员 ID → 租户内唯一姓名”；姓名重复时要求改用 ID 或分销员 ID。
- [x] 解析销售时间支持 `yyyy-MM-dd HH:mm:ss`、`yyyy-MM-dd HH:mm`、`yyyy-MM-dd`；空值使用导入时间，同单非空时间必须一致。
- [x] 所有行先形成按外部单号分组的校验结果；存在错误时将批次置为 `FAILED`、逐行写 `sale_import_error`，不调用 writer。
- [x] 校验通过后由 `MallSaleOrderWriter` 在一个事务中逐单构造 `SaleSubmitBody`：每个溯源码一个 `qty=1` 明细项，设置 `skuId`、`barcode`、`traceCodes` 和唯一 `requestId`。
- [x] `requestId` 使用 `SHA-256(tenantId + "|" + mchId + "|" + externalOrderNo)`；重复导入由现有销售幂等再次兜底。
- [x] writer 全部成功后批次置 `SUCCESS`；任一异常回滚全部销售单，再由导入服务把批次置 `FAILED` 并保存顶层错误。

### Task 4: 上传入口、模板和批次错误明细

**Files:**
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/sales/controller/MallSaleImportController.java`
- Create: `admin/src/api/fawrs/mallSale.ts`
- Modify: `admin/src/api/fawrs/types.ts`
- Modify: `admin/src/views/fawrs/sale/index.vue`
- Create: `admin/src/views/fawrs/sale/MallSaleImportDialog.vue`
- Test: `admin/src/views/fawrs/sale/mallSaleImportUtils.test.ts`

**Interfaces:**
- `GET /fawrs/mall-sale/import/template`
- `POST /fawrs/mall-sale/import`（`multipart/file`）
- `GET /fawrs/mall-sale/batch/page`
- `GET /fawrs/mall-sale/batch/{id}`（含错误行）

- [x] 三个接口均要求 `fawrs:mallSale:import`；批次详情校验当前租户，不接受跨租户 ID。
- [x] 模板列固定为“外部订单号、店员账号或分销员ID、门店编码、销售时间、溯源码URL或码值、备注”，并注明一行一码、无店员时门店必填。
- [x] 销售查询页增加“商城补报”按钮，仅有权限时显示；弹窗支持下载模板、上传 `.xlsx`、展示批次结果和逐行错误。
- [x] 批次列表展示文件名、状态、总行数、订单数、重复数、操作人和时间；错误抽屉展示 Excel 行号、外部单号、码值和原因。
- [x] 销售单列表和详情将 `source=mall` 显示为“商城补报”，并展示外部单号、外部销售时间和补报批次。
- [x] 前端结果文案明确：“校验失败时不会生成任何销售单”；重复外部单显示为幂等跳过而非新增。
- [x] 运行前端工具测试和 `npm run build:prod`。

### Task 5: 全量验证、OEM 种子和部署文档

**Files:**
- Create: `deploy/V40-DEPLOY.md`
- Modify: `docs/superpowers/plans/2026-12-29-mall-sale-import-phase-e.md`（勾选完成项）
- Regenerate: `server/script/sql/fawrs/fawrs-oem-seed.sql`

- [x] 运行 `mvn -pl ruoyi-modules/fawrs-business -am -DskipTests=false -Dtest='org.dromara.fawrs.**' -Dsurefire.failIfNoSpecifiedTests=false test`，要求 0 failures / 0 errors。
- [x] 在一次性 MySQL 5.7 临时库完整执行 V1–V40；验证唯一索引允许历史 `NULL` 外部单号，并验证重复分销员 ID/外部单号冲突。
- [x] 重新生成并回导 OEM 种子，确认 `mall_mch_id`、`mall_distribution_id`、导入表和 `900501` 存在。
- [x] 运行 `git diff --check`，检查无凭证、无构建产物、无误加无关文件。
- [x] 编写部署顺序：预检 → V40 → 后端/Admin → 平台配置 mch_id → 店员配置分销员 ID → 测试 Excel。
- [ ] 用测试企业验证完整链路：Excel 补报 → 销售单/码周期/佣金 → 顾客领奖 → 退货冲正；重复文件不新增订单，错误文件零落单。
