# 溯源标签双交付与条码发码 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让发码清单按厂家条码逐行选择和批量设置，并同时支持纯 QR、含商品资料的标签 PNG ZIP 与可拖拽模板的浏览器批量打印。

**Architecture:** 商品条码通过 `barcodeId → skuId/productId` 绑定发码行；批量发码按行内批次名称分组并共用全局溯源序列。模板新增可空 `design_json`，旧 flex 布局继续回退；HTML 与 PNG 共用标签数据和毫米布局，分别由浏览器 CSS 与 Java2D 渲染。

**Tech Stack:** Spring Boot 3 / MyBatis-Plus / MySQL 5.7 / Vue 3 / TypeScript / Element Plus / Java2D / ZXing / Playwright。

## Global Constraints

- 不改变 `SY+全局序号`、HMAC 防伪、状态机和领奖链路。
- 条码在企业内唯一；发码必须校验 `barcodeId` 属于当前企业及提交的 `skuId`。
- 标签尺寸 15–100mm，QR 不小于 5mm，字号 4–20pt，单次打印/标签图最多 2,000 枚。
- 单次发码每行 1–100,000 枚，合计最多 200,000 枚；所有批次行在同一事务内完成。
- 旧模板 `design_json` 为空时保持现有 QR 左/上布局。
- 不做 A4 多列、旋转、图片上传或条形码图形生成。
- 不执行 `git commit`、`git push`；只修改工作区并验证。

---

### Task 1: 条码级发码选项与批量发码

**Files:**
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/masterdata/mapper/ProductSkuMapper.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeSkuService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/dto/QrcodeGenerateBody.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeGenerateService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/controller/QrcodeController.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeImportIntegrationTest.java`

**Interfaces:**
- Produces: `QrcodeSkuService.BarcodeSnapshot requireBarcode(Long barcodeId, Long skuId)`；`pageBarcodeOptions(keyword, pageQuery)`。
- Produces: `POST /fawrs/qrcode/batch/generate-rows`，请求 `{activityId, items:[{barcodeId,skuId,quantity,seqLen,batchName}]}`，返回 `List<QrcodeBatch>`。

- [x] **Step 1: 加失败测试**

在 `importFlow` 或新测试中调用 `generate-rows`：同一 SKU 的两个条码各生成 1 枚、批次名相同；断言返回 1 个批次、2 个 `batch_item`，两枚码的 `barcode` 分别是所选条码。再用 B 企业条码或错误 `skuId` 请求，断言业务 code 非 200 且没有新增码。

- [x] **Step 2: 运行并确认红灯**

Run: `mvn -pl ruoyi-admin -am -Pdev -DskipTests=false -Dsurefire.failIfNoSpecifiedTests=false -Dtest=QrcodeImportIntegrationTest test`
Expected: `generate-rows` 不存在或条码字段未持久化。

- [x] **Step 3: 实现条码查询和按批次分组**

SQL 从 `sku_barcode b join product_sku s join product p` 逐条码返回 `barcode_id/barcode/sku_id/product_id/...`。`QrcodeGenerateBody.Item` 增加 `barcodeId/batchName`。保留原 `generate` 单批次入口；新增 `generateRows` 校验所有行后按 `batchName` 分组，在一个事务内复用现有发号逻辑。

- [x] **Step 4: 跑绿并验证旧入口**

重跑该测试类 6+ 项；原 `/batch/generate` 测试仍通过。

### Task 2: V30 与设计布局模型

**Files:**
- Create: `server/script/sql/fawrs/V30__fawrs_label_designer.sql`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodePrintTemplate.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/dto/QrcodeLabelDesign.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodePrintService.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodePrintIntegrationTest.java`

**Interfaces:**
- Produces: `QrcodeLabelDesign parseDesign(String json, widthMm, heightMm)`；空 JSON 返回 `null`。
- Produces: 模板 API 字段 `designJson`。

- [x] **Step 1: 加结构与校验测试**

测试保存合法 `designJson` 后详情/列表可返回；越界 x/y、非法 type、缺少 QR、错误 align 返回业务错误；旧模板空值仍可保存。

- [x] **Step 2: 运行确认红灯**

Expected: 新列/字段不存在或非法布局未被拒绝。

- [x] **Step 3: 迁移与白名单校验**

V30 只 `add column design_json mediumtext null`。DTO 使用 Jackson 解析，校验 version=1、元素 ID 唯一、坐标尺寸在标签内、QR 唯一且 5mm 以上、文本类型白名单和字号范围。

- [x] **Step 4: 更新本地测试库并重跑**

用 JDBC 执行 V30 到 `fawrs_test`，重跑 `QrcodePrintIntegrationTest`。

### Task 3: HTML 绝对定位与共享标签数据

**Files:**
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodePrintService.java`
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodePrintIntegrationTest.java`

**Interfaces:**
- Produces: `List<LabelData> loadLabels(batchId, template, skuId, seqStart, seqEnd)`；`buildHtml(template, labels)`。

- [x] **Step 1: 加 HTML 断言**

自定义布局中把货号放在 `x=22mm`、颜色放在 `y=10mm`，断言 HTML 包含 `position:absolute;left:22mm`、对应商品值和 QR data URL；旧模板仍含 `layout-qr_left`。

- [x] **Step 2: 确认红灯后实现**

把数据选择从 `renderHtml` 抽出；自定义布局按元素输出 mm 坐标、宽高、字号、加粗和对齐，所有值 HTML 转义。空 `designJson` 走原逻辑。

- [x] **Step 3: 跑打印测试类**

Expected: 新旧布局测试全部通过。

### Task 4: 商品标签 PNG ZIP

**Files:**
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeLabelImageService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/controller/QrcodePrintController.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodePrintService.java`
- Add binary: `server/ruoyi-modules/fawrs-business/src/main/resources/fonts/NotoSansSC-Regular.ttf` and OFL license
- Test: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodePrintIntegrationTest.java`

**Interfaces:**
- Produces: `GET/POST /fawrs/qrcode/batch/{batchId}/label-images.zip`，参数同 `print.html`。

- [x] **Step 1: 加 ZIP 测试**

请求 2 枚码的标签图 ZIP，断言两个 `SY*.png` 条目、PNG 签名和宽度约 `40mm*12px/mm`；纯 QR ZIP 仍为 300×300。

- [x] **Step 2: 确认红灯后实现**

Java2D 按 12px/mm 绘制白底、QR、文本和裁剪省略；从 classpath 加载中文字体。ZIP 条目使用溯源码文件名，响应类型 `application/zip`。控制器同时接受 GET/POST 以兼容旧 Admin。

- [x] **Step 3: 跑测试并人工查看一张 PNG**

将测试/本地生成的 PNG 放到 `output/playwright/` 并用图片查看器确认中文不是方框、货号颜色尺码可辨。

### Task 5: Admin 条码发码清单

**Files:**
- Modify: `admin/src/api/fawrs/qrcode.ts`
- Modify: `admin/src/views/fawrs/qrcode/components/GenerateCodeDialog.vue`

**Interfaces:**
- Consumes: `pageQrcodeSku` 返回的 `barcodeId`；`generateQrcodeRows`。

- [x] **Step 1: 改搜索结果与已选表**

搜索结果逐条码显示并支持多选；已选清单增加条码、批次名称。数量/位数/批次可逐行编辑。

- [x] **Step 2: 一键设置与提交分组**

实现“应用到勾选行/全部行”，默认批次名沿用活动+时间；提交调用 `generate-rows`，保留数量和 200,000 上限校验。

- [x] **Step 3: 构建验证**

Run: `PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH" npm run build:prod` in `admin`.

### Task 6: Admin 拖拽设计器与标签图下载

**Files:**
- Modify: `admin/src/api/fawrs/qrcode.ts`
- Modify: `admin/src/views/fawrs/qrcode/components/PrintTemplateDialog.vue`
- Create: `admin/src/views/fawrs/qrcode/components/LabelDesignerCanvas.vue`
- Modify: `admin/src/views/fawrs/qrcode/components/PrintDialog.vue`
- Modify: `admin/src/views/fawrs/qrcode/index.vue`

**Interfaces:**
- Produces: 可序列化 `QrcodeLabelDesign`，保存到 `designJson`。

- [x] **Step 1: 实现画布和属性编辑**

画布按 mm 比例渲染；Pointer Events 拖动选中元素，1mm 吸附并限制边界；右侧编辑 x/y/w/h、字号、加粗、对齐。支持添加/删除字段和旧模板转初始布局。

- [x] **Step 2: 接入保存和模板列表**

保存时同时提交 `widthMm/heightMm/showFields/designJson`；重新打开模板可还原。保留默认模板和删除操作。

- [x] **Step 3: 接入标签图 ZIP**

`PrintDialog` 底部增加“下载商品标签图 ZIP”，复用筛选条件和 GET 鉴权下载；`index.vue` 保持“打印标签”入口。

- [x] **Step 4: 构建与浏览器验证**

Admin 构建成功；用 Playwright 打开页面，拖动元素、保存、重开、生成 HTML 和下载标签图，截图存 `output/playwright/`。

### Task 7: 文档、全量回归与部署包

**Files:**
- Modify: `docs/PRD.md`
- Modify: `docs/API.md`
- Modify: `docs/DATA-DICTIONARY.md`
- Modify: `docs/DEPLOY.md`
- Create/Update: `deploy/out/` 新部署包与迁移目录

- [x] **Step 1: 更新文档**

说明条码级发码、批次合并、V30、纯 QR 与标签图 ZIP 的区别，以及拖拽设计器边界。

- [x] **Step 2: 跑后端相关测试**

`QrcodeRecordIntegrationTest`、`QrcodeImportIntegrationTest`、`QrcodePrintIntegrationTest`、`QrcodeSchemaIntegrationTest`、`QrcodeReportIntegrationTest` 共 36 项全部通过。

- [x] **Step 3: 打包并核对内容**

构建 `ruoyi-admin.jar` 和 `admin/dist`；在 `deploy/out` 生成带日期的新 Admin 包和 V30 SQL，确认包含 PrintDialog/LabelDesigner 资源。输出 SHA-256 与生产升级顺序。

