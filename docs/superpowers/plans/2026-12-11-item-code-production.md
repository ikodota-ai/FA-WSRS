# 企业单件码与“一批一活动” Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在不改变平台溯源码全局唯一性和领奖资金链路的前提下，支持仅溯源、仅企业单件码、两者同时生成，以及单件码文本/Code128 打印。

**Architecture:** 复用现有 `qrcode_activity -> qrcode_batch -> qrcode_batch_item -> qrcode_unique_code` 层级；新手工流程约定一批一个活动，历史一对多数据保留。`qrcode_unique_code` 一行对应一件商品，新增可空 `item_code` 与单件序号；仅单件码时 `unique_value` 为空。新增 `qrcode_item_sequence`，按 `tenant_id + barcode` 原子续号。

**Tech Stack:** Java 17 release、Spring Boot 3.5、MyBatis-Plus、MySQL 5.7、ZXing 3.5.3、Vue 3 + Element Plus + Vite、JUnit 5。

## Global Constraints

- 不修改或回滚与本任务无关的历史未提交改动；不执行 `git commit`、`git push`。
- `unique_value` 继续保持全平台唯一；不得改成企业联合唯一。
- `item_code` 只在 `tenant_id` 内唯一，不进入公开领奖 URL。
- 新单件码固定为 `{trimmedBarcode}-{zeroPaddedSequence}`；历史码值不改写。
- 溯源前缀统一大写、去掉末尾 `-` 后补一个 `-`，序号仍使用全局序列。
- MySQL 5.7 不支持 `ADD COLUMN IF NOT EXISTS`；V31 按对象逐项执行，生产先跑 information_schema 预检。
- 测试库默认 `fawrs_test`；需要保留本地演示数据时，使用独立库 `fawrs_test_v31`，并通过 `SPRING_DATASOURCE_DYNAMIC_DATASOURCE_MASTER_URL` 覆盖连接。
- Maven 必须带 `-P dev -DskipTests=false`，否则测试会被静默跳过。
- 每个生产行为先写失败测试并确认红灯，再做最小实现；任务结束运行相关回归。

---

### Task 1: V31  schema 与码值规则

**Files:**
- Create: `server/script/sql/fawrs/V31__fawrs_item_code_production.sql`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeCodeRules.java`
- Create: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/qrcode/QrcodeCodeRulesTest.java`
- Modify: `server/script/sql/fawrs/fawrs-oem-seed.sql`
- Modify: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeSchemaIntegrationTest.java`

**Interfaces:**
- Produces: `QrcodeCodeRules.normalizeTracePrefix(String)`、`formatSequence(long,int)`、`formatItemCode(String,long,int)`、`validateItemCodeLength(String)`。

- [x] **Step 1: 写码值规则单元测试**

覆盖：`null/空白/SY-/sy` 规范化；非法字符、33 字符前缀；`9999 -> 10000` 自然扩位；`690000000001 + 1 + 8 -> 690000000001-00000001`；超过 96 字符拒绝。

- [x] **Step 2: 运行并确认红灯**

Run: `cd server && mvn -P dev -pl ruoyi-modules/fawrs-business -am -DskipTests=false -Dtest=QrcodeCodeRulesTest -Dsurefire.failIfNoSpecifiedTests=false test`
Expected: 编译失败，`QrcodeCodeRules` 不存在。

- [x] **Step 3: 实现规则与 V31**

`QrcodeCodeRules` 使用纯静态方法；前缀正则 `[A-Z0-9_-]{1,32}`，只移除末尾所有 `-` 后补一个 `-`。V31 增加 `claim_enabled`、批次双开关、批次明细单件序号区间、码表单件字段和索引、`qrcode_item_sequence`，并放宽 `unique_value/seq_num/seq_len` 与批次明细溯源序号字段为可空。

- [x] **Step 4: 更新 schema 测试和全量种子**

在 `QrcodeSchemaIntegrationTest` 增加 V31 断言：新表存在、`uk_quc_tenant_item` 为联合唯一、`unique_value` 可为 `NULL`。同步 OEM 种子中的建表语句和 `qrcode_activity.reward_rule` 可空定义。

- [x] **Step 5: 跑绿并检查迁移**

Run: 同 Step 2，另跑 `QrcodeSchemaIntegrationTest`。使用 MySQL 5.7 兼容语法，不使用 CTE、窗口函数或 `IF NOT EXISTS`。

### Task 2: 三种发码模式与企业内续号

**Files:**
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeItemSequence.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/mapper/QrcodeItemSequenceMapper.java`
- Create: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeItemCodeIntegrationTest.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/dto/QrcodeGenerateBody.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeBatch.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeBatchItem.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeUniqueCode.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeGenerateService.java`
- Modify: `server/ruoyi-admin/src/test/resources/sql/fawrs-qrcode-clean.sql`
- Modify: `server/ruoyi-admin/src/test/resources/sql/fawrs-qrreport-clean.sql`

**Interfaces:**
- Consumes: Task 1 的格式方法。
- Produces: `QrcodeGenerateBody.traceEnabled/itemEnabled/tracePrefix`；批次 `traceEnabled/itemEnabled`；码记录 `itemCode/itemSeqNum/itemSeqLen`。

- [x] **Step 1: 写失败集成测试**

使用 `fawrs-qrreport-seed.sql` 和清理脚本，覆盖：旧请求默认仅溯源；`itemEnabled=true,traceEnabled=false` 时 `unique_value` 为空且不增加全局序列；双模式两值同一行；同企业同条码第二批续号；企业 B 同条码从 1 开始；前缀写入完整码值。

- [x] **Step 2: 确认红灯**

Run: `cd server && mvn -P dev -pl ruoyi-admin -am -DskipTests=false -Dtest=QrcodeItemCodeIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false test`
Expected: 请求字段不存在或断言失败。

- [x] **Step 3: 实现原子发号和生成逻辑**

`QrcodeItemSequenceMapper.allocate(tenantId,barcode,count)` 使用 `INSERT ... ON DUPLICATE KEY UPDATE current_value=current_value+#{count}`，随后在同一事务直接查询 `current_value`。这是并发死锁修复后的最终方案：避免先 `INSERT IGNORE` 再更新造成的 S→X 锁升级，也避免自增主键覆盖 `LAST_INSERT_ID()`。`QrcodeGenerateService` 按条码行分配单件区间；全局序列只在 traceEnabled 时分配；每条商品仍只 insert 一行。

- [x] **Step 4: 增加并发与回滚断言**

两个线程同时为同一条码申请数量，断言区间不重叠；制造重复 `item_code` 或非法输入后，断言批次、码和序号均回滚。若并发测试受事务上下文限制，直接在 mapper 层验证原子区间。

- [x] **Step 5: 跑绿并执行既有发码回归**

运行新测试及 `QrcodeImportIntegrationTest`、`QrcodePrintIntegrationTest`、`QrcodeReportIntegrationTest`。

### Task 3: 可选领奖与一批一活动

**Files:**
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/domain/QrcodeActivity.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeActivityService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeLandingService.java`
- Modify: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeItemCodeIntegrationTest.java`
- Modify: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeClaimOrderIntegrationTest.java`

**Interfaces:**
- Produces: `QrcodeActivity.claimEnabled`；旧活动/旧请求默认 `"1"`。

- [x] **Step 1: 写失败测试**

覆盖 `claimEnabled=false` 且 `rewardRule=null` 可创建、编辑和启用；`true` 时仍强制红包与时间窗；关闭领奖的活动不创建加微意图/支付单，公开页不出现红包领取动作。

- [x] **Step 2: 确认红灯后实现**

只在 `claimEnabled=true` 时调用 `validateRewardRule/validateTimeWindow`；关闭时将 `rewardRule` 置空。公开落地页在现有状态判断前识别 `claimEnabled=false`，进入纯溯源展示，不调用加微或红包服务。

- [x] **Step 3: 跑领奖回归**

运行新测试与 `QrcodeClaimOrderIntegrationTest`、`QrcodeClaimIntegrationTest`，确认开启领奖的旧链路不变。

### Task 4: 单件码明细、导出与批次交付

**Files:**
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/dto/QrcodeCodeQuery.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/dto/QrcodeCodeView.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/dto/QrcodeCodeExportRow.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeRecordService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeExportService.java`
- Modify: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodeRecordIntegrationTest.java`

**Interfaces:**
- Produces: `QrcodeCodeQuery.codeKind=TRACE|ITEM`，默认 `TRACE`；视图和导出行新增 `itemCode`。

- [x] **Step 1: 写失败测试**

插入仅溯源、仅单件、双模式三条记录；默认分页只返回两条含 `unique_value` 的记录，`codeKind=ITEM` 返回两条含 `item_code` 的记录。断言导出含“单件码”，跨租户和商家/门店 scope 不放大。

- [x] **Step 2: 确认红灯后实现查询与导出**

`TRACE` 条件为 `unique_value is not null`，`ITEM` 条件为 `item_code is not null`；保持现有租户拦截、数据权限和导出权限。批次码值 Excel 同时输出溯源码、单件码、商品条码和两类序号。

- [x] **Step 3: 跑记录与导出测试**

运行 `QrcodeRecordIntegrationTest`，再跑 `QrcodeSchemaIntegrationTest`。

### Task 5: 单件码 Code128 与模板模式校验

**Files:**
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeBarcodeRenderer.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodePrintService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodeLabelImageService.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/qrcode/service/QrcodePrintController.java`
- Modify: `server/ruoyi-admin/src/test/java/org/dromara/fawrs/QrcodePrintIntegrationTest.java`

**Interfaces:**
- Produces: 元素类型 `itemCode`、`itemBarcode`；`QrcodeBarcodeRenderer.pngBase64(String,int,int)` 与 `draw(...)`。

- [x] **Step 1: 写失败测试**

仅单件码批次使用含 `itemBarcode` 的模板，HTML 含 Code128 PNG 与 `item_code` 文本；标签 ZIP 的 PNG 尺寸和条目正确；仅单件批次选含 `qrcode` 模板返回明确业务错误；仅溯源批次选 `itemBarcode` 同样拒绝；旧模板测试保持通过。

- [x] **Step 2: 确认红灯后实现**

从设计 JSON 收集元素类型并校验批次 `traceEnabled/itemEnabled`。ZXing `Code128Writer` 只编码 `item_code`；HTML 输出 base64 PNG，Java2D 按元素毫米框绘制。文件命名在无溯源码时使用单件码。

- [x] **Step 3: 人工查看样图并回归**

生成一张含货号、颜色、尺码、单件码文字和 Code128 的 PNG，保存到 `output/playwright/item-label-sample.png` 并查看；运行 `QrcodePrintIntegrationTest`。

### Task 6: Admin 活动、发码、记录和设计器

**Files:**
- Modify: `admin/src/api/fawrs/qrcode.ts`
- Modify: `admin/src/api/fawrs/qrcodeRecord.ts`
- Modify: `admin/src/views/fawrs/qrcode/index.vue`
- Modify: `admin/src/views/fawrs/qrcode/components/GenerateCodeDialog.vue`
- Modify: `admin/src/views/fawrs/qrcode/components/CodeRecordTab.vue`
- Modify: `admin/src/views/fawrs/qrcode/components/CodeDetailDrawer.vue`
- Modify: `admin/src/views/fawrs/qrcode/components/PrintDialog.vue`
- Modify: `admin/src/views/fawrs/qrcode/components/PrintTemplateDialog.vue`
- Modify: `admin/src/views/fawrs/qrcode/components/LabelDesignerCanvas.vue`

- [x] **Step 1: 扩展类型和活动表单**

`QrcodeActivity` 增加 `claimEnabled`；`QrcodeBatch` 增加双开关；发码请求增加 `traceEnabled/itemEnabled/tracePrefix`。活动弹窗用 switch 控制领奖配置，关闭时隐藏或禁用红包和时间校验。

- [x] **Step 2: 改造发码弹窗**

顶部提供溯源/单件 switch 和前缀输入，至少一种模式的前端校验；新手工提交不再要求逐行批次名，批次名默认活动名。提交成功提示“一批一活动”，并禁止向已有批次的活动继续追加。

- [x] **Step 3: 增加单件码记录与模板元素**

记录 Tab 增加“溯源码/单件码”切换和单件码列、导出；详情显示两个码值。设计器字段区增加“单件码文字”“单件码 Code128”，画布示例使用 `690000000001-00000001`，属性、拖拽和保存复用现有元素机制。

- [x] **Step 4: Lint、构建和浏览器冒烟**

Run: `cd admin && PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH" npx eslint <changed files>`
Run: `npm run build:prod`
浏览器验证：关闭领奖建活动；生成仅单件码；重开模板添加 Code128；保存/重开；生成 HTML 与 PNG ZIP；单件码记录可查；再生成双模式批次。截图存 `output/playwright/`。

### Task 7: 文档、全量回归和部署包

**Files:**
- Modify: `docs/PRD.md`
- Modify: `docs/API.md`
- Modify: `docs/DATA-DICTIONARY.md`
- Modify: `docs/DEPLOY.md`
- Modify: `deploy/QRCODE-LABEL-UPGRADE.md` or create V31 升级说明
- Create: `deploy/qrcode-v31-preflight.sql`
- Modify: `docs/superpowers/plans/2026-12-11-item-code-production.md`

- [x] **Step 1: 更新文档**

说明三种发码组合、一批一活动、前缀与单件码格式、V31 可空约束、Code128 边界和“单件码不参与领奖”。部署文档明确先执行 V31 再替换新 jar。

- [x] **Step 2: 跑相关后端回归**

运行 `QrcodeCodeRulesTest`、`QrcodeItemCodeIntegrationTest`、`QrcodeRecordIntegrationTest`、`QrcodePrintIntegrationTest`、`QrcodeImportIntegrationTest`、`QrcodeSchemaIntegrationTest`、`QrcodeReportIntegrationTest`、`QrcodeClaimOrderIntegrationTest`，记录实际测试数。

- [x] **Step 3: 打包与核对**

`mvn -P prod -pl ruoyi-admin -am package -DskipTests`；复制 jar、`admin/dist`、V26–V31 和预检 SQL 到 `deploy/out/fawrs-item-code-20261211/`，生成 tar.gz 与 SHA-256。核对 jar 内字体和 Code128 类、Admin 资源包含新组件。

- [x] **Step 4: 本机新 jar 冒烟**

重启 8081，确认欢迎语；用测试企业实际请求仅单件码批次的记录和标签 ZIP，确认 HTTP 200、PNG 条目数与码数量一致。最终汇报测试证据、产物校验值和生产升级顺序。

## 最终验证记录（2026-12-11）

- 后端：`QrcodeCodeRulesTest` 5 项；Admin 二维码相关集成测试 83 项；合计 88 项，Failures=0、Errors=0、Skipped=0，`BUILD SUCCESS`。日志：`/tmp/fawrs-v31-full-regression-current.log`。
- 前端：`npm run build:prod` 成功；V31 相关 Admin 文件 ESLint 退出码 0；`git diff --check` 通过。
- 浏览器：模板保存后重开仍保留 Code128 与单件码；仅单件批次 HTML 为 2 枚标签、PNG ZIP 为 2 张 480×360 图片；QR ZIP 返回“未生成溯源码”业务错误；记录和两个 Excel 均含单件码；双模式 2 条记录均同时含 `traceCode` 与 `itemCode`，码档案同时展示两个码值。
- 预检：在 MySQL 5.7.10 的无 `item_code` 空库和已有 `item_code` 的 V31 库均执行成功；旧库重复码检查自动跳过。
- 产物：`deploy/out/fawrs-item-code-20261211.tar.gz`，SHA-256 `912ec2e38a1236f26c8e82682a57a7956a1e6b801669742334210f422871530b`。包内 `SHA256SUMS` 共 514 个文件，全部校验通过。
- 运行环境说明：本机当前仅检测到 JDK 25/24/8，测试由 JDK 25 执行；发布 jar 内业务类为 major version 61（Java 17），生产使用 JDK 17。
