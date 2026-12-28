# 门店日结与结算台账开发建议（并行 Agent 交接稿）

- 日期：2026-12-28
- 状态：建议稿，尚未完成业务评审
- 目标读者：负责后续开发的 Agent / 工程师
- 本轮建议范围：**只做第一阶段：销售净额汇总、比例台账、日结单、独立支付单、Mock 支付与回调幂等；不做真实自动分账。**

> 本报告不是“可以无视现有代码直接重写”的许可。开始前必须再次核对工作区状态、最新迁移版本和当前分支；如与本报告冲突，以现有代码和用户最新指令为准，并先提出冲突。

---

## 0. 给并行 Agent 的硬约束（先读）

当前工作区已有与本需求无关的企微、部署和凭证文档改动。**不得回滚、清理、暂存、提交或格式化这些改动。**

建议本轮只新增或修改以下范围：

1. 新后端包：`org.dromara.fawrs.settlement.**`
2. 新数据库迁移：`server/script/sql/fawrs/Vxx__fawrs_settlement.sql`
3. 新测试：
   - `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/settlement/**`
   - 如需 Spring 集成测试，新增 `server/ruoyi-admin/src/test/java/org/dromara/fawrs/Settlement*IntegrationTest.java`
4. 新前端文件：
   - `admin/src/api/fawrs/settlement.ts`
   - `admin/src/views/fawrs/settlement/**`
   - 门店端页面建议放到第二阶段；若确需本轮新增，只新增 `app/src/pages/settlement/**`，`app/src/pages.json` 由指定负责人统一修改。
5. 文档只允许在 `docs/API.md`、`docs/DATA-DICTIONARY.md` 末尾追加结算章节，或补充本文件；不要重写他人正在修改的章节。

明确禁止顺手修改：

- `org.dromara.fawrs.sales.**`：销售上报、退货、OCR、ERP 推送主链路；
- `org.dromara.fawrs.billing.**`：SaaS 件数充值、余额和计费流水；
- `org.dromara.fawrs.integration.pay.**`：现有充值 `PayService` / `PayOrder`；
- `org.dromara.fawrs.qrcode.**` 中的领奖支付、商家转账和回调；
- `WXBizMsgCrypt.java` 及其测试；
- `deploy/**`、Nginx、服务器更新脚本；
- 全局租户配置、安全配置和其他模块的 `pom.xml`；
- 全项目格式化、批量重命名、无关依赖升级。

迁移版本规则：

- 当前可见最新版本为 `V35`，但另一个并行任务可能已经占用下一版本。
- **不要直接假定使用 V36。** 开始前执行 `ls server/script/sql/fawrs/V*.sql` 和 `git status --short`，在交接渠道登记拟使用的版本号后再创建。
- 新迁移优先只 `CREATE TABLE` 和新增菜单；若必须改老表，先停止并说明原因。
- 菜单 ID 必须先查 `sys_menu` 和现有迁移占用，不得直接沿用或猜测 `901305` 等号码。

Git 规则：

- 如可使用独立 worktree/分支，优先使用 `feature/settlement-daily`。
- 如必须共用当前工作区，提交时只 add 本任务明确拥有的文件，禁止 `git add -A`。
- 不提交贝来米 PDF、真实商户密钥、证书或无关的本地文件。

---

## 1. 业务背景与已确认诉求

业务形态：

1. 供应商向门店铺货；
2. 门店每笔销售通过现有 FA-WSRS 上报；
3. 每天按销售情况和约定比例计算供应商、门店、分销商、平台等各方金额；
4. 门店可扫码向供应商支付日结货款；
5. 顾客也可以扫码向门店或供应商付款；
6. 理想情况下，支付完成后按比例自动分给供应商、分销商等参与方；
7. 比例及计算基数后续需要可配置。

用户已明确的现状/意向：

- 目前消费者货款应先进入门店（商户）账户；
- 希望未来顾客购买某供应商商品时，也能直接支付并自动分账；
- 日结扫码的付款方是门店，主要收款方是供应商；
- 同时存在顾客付给门店、顾客付给供应商的可能；
- 分账比例和计算口径后续做成可选配置。

**本阶段必须把“自动算账”与“支付渠道自动分账”分开：**

- 自动算账：FA-WSRS 可以实现；
- 日结收款：可通过普通扫码支付实现；
- 真正把资金自动分到多个接收方：需要微信/支付宝/贝来米或持牌机构的额外产品，当前资料不足，不能承诺已实现。

---

## 2. 现有系统事实与可复用边界

### 2.1 销售域可作为数据来源，但金额口径不是实收

现有：

- `sale_order`：
  - `tenant_id`、`store_id`、`merchant_id`；
  - `order_no`、`status`；
  - `total_qty`、`returned_qty`；
  - `total_amount`；
  - `biz_date`。
- `sale_order_item`：SKU、数量、退货数量、`unit_price`、`amount`。
- `sale_return_order` / `sale_return_item`：退货数量和退货金额，退货单只有 `create_time`，没有独立 `biz_date`。
- 销售状态：`submitted`、`partial_returned`、`voided`。

关键事实：

> `sale_order.total_amount` 和 `sale_order_item.amount` 当前是**吊牌价口径**，不是顾客实付金额，也没有优惠、折扣、支付手续费等完整字段。

因此第一阶段只能把结算基数明确命名为：

```text
REPORTED_TAG_AMOUNT：已上报销售吊牌金额 - 退货/作废金额 + 手工调整
```

不得在界面或代码中把它称为“实际销售额”或“实收金额”。

未来若要支持 `ACTUAL_PAID_AMOUNT`，需要另行评审并修改销售/收银链路，增加实收、优惠、支付流水等字段；本阶段不要擅自改 `SaleService` 或销售提交 DTO。

### 2.2 现有支付表不能直接复用

- `pay_order` 是 SaaS 件数充值订单，绑定 `packageId`、买赠数量、租户计费到账；
- `PayService.createRechargeOrder(...)` 的语义和配置均围绕充值；
- `PayNotifyController` 收到支付成功后调用 `RechargeService.creditPaid(...)`；
- `qrcode_payment_order` 是领奖/商家转账订单，不是顾客收款或供应商结算。

因此：

- **不要往 `pay_order` 塞日结业务字段；**
- **不要让日结回调进入 `RechargeService`；**
- **不要复用 `qrcode_payment_order`；**
- 如需复用微信签名、AES-GCM 等底层工具，只能在不修改现有类行为的前提下提取或复制，并先评估并行冲突。第一阶段建议通过新的结算支付适配器隔离。

### 2.3 多租户和数据权限

- 新表应保留 `tenant_id`，默认走现有 MyBatis-Plus 租户插件，不得随意加入租户排除表；
- 后台接口从 `LoginHelper.getTenantId()` 获取租户，不接受前端传入任意 `tenantId`；
- 门店/店员/商家使用 `StoreLoginUser` 和现有 `FawrsLoginHelper`：
  - 门店、店员只能看本店；
  - 商家只能看名下门店；
  - 后台租户用户只能看本租户；
- 支付回调无登录态，必须先验签/解密，再按全局唯一支付单号使用 `TenantHelper.ignore(...)` 查单，参考 `RechargeService.creditPaid` 的跨租户处理方式。

---

## 3. 第一阶段明确做什么、不做什么

### 3.1 本轮做

1. 供应商—门店结算规则及多方比例快照；
2. 按日汇总销售、退货和手工调整；
3. 生成日结单、查看明细、确认/取消；
4. 自动计算各方应结金额并保存比例快照；
5. 生成独立的日结支付单和扫码链接；
6. Mock 支付成功、主动查单、支付回调幂等；
7. 支付金额、商户号、订单状态和租户校验；
8. 后台基础页面；门店端只读日结单和二维码可作为第二小步；
9. 单元/集成测试和接口文档。

### 3.2 本轮明确不做

- 不接微信/支付宝/贝来米的真实分账接口；
- 不做商户进件、余额、提现、转账、代付；
- 不做平台资金池或“先归集再分发”；
- 不做顾客预支付、POS 收银替代、购物车多供应商拆单；
- 不做铺货库存、出入库、盘点；
- 不修改销售上报和退货主流程；
- 不做任意公式引擎、复杂阶梯返利；
- 不做已支付日结单的在线退款；退款先通过负数调整/下一周期处理。

---

## 4. 建议的业务流程

```text
现有销售上报/退货
        ↓
按租户 + 门店 + 日期读取未纳入结算的销售/退货事件
        ↓
生成 DRAFT 日结单（销售、退货、调整、净额、各方比例快照）
        ↓
供应商/有权限用户核对并确认 → CONFIRMED
        ↓
选择收款供应商商户号，创建日结支付单/二维码 → PAYING
        ↓
门店扫码付款
        ↓
渠道回调或主动查单 → 验签、金额校验、幂等入账
        ↓
日结单 → PAID；保存渠道单号和支付时间
        ↓
后续退货/迟到销售进入下一张日结单作为调整，不回改已支付账单
```

注意：日结支付是一笔新的 B2B/货款结算交易，不是对原顾客支付订单的分账。

---

## 5. 结算口径建议

### 5.1 销售和退货事件

第一阶段建议采用以下记账口径：

| 来源 | 金额符号 | 会计日期建议 |
|---|---:|---|
| 销售单 `SALE` | `+total_amount` | `sale_order.biz_date` |
| 退货/作废单 `RETURN` | `-total_amount` | `DATE(sale_return_order.create_time)` |
| 手工调整 `MANUAL` | 带符号金额 | 调整单指定日期，必须填原因 |

说明：

- 不要简单排除 `voided` 销售单后又计入它的退货单，否则可能少计或多计；建议“原销售正向计入，退货/作废负向计入”；
- 退货按实际退货发生日形成负数事件，避免修改已经确认的历史日结单；
- 对于会计日期属于已锁定/已支付期间的迟到销售或退货，进入下一张可处理日结单，并标记 `LATE_SALE` / `LATE_RETURN`；
- 每张销售单或退货单只能被纳入一次结算明细，需用唯一约束或等效强校验防重。

### 5.2 金额和比例

新结算域统一使用：

- 数据库金额字段：`bigint`，单位**分**；
- 比例：`decimal(9,6)`，按百分比存储，例如 `80.000000` 表示 80%；
- 计算使用 `BigDecimal`，禁止 `double`；
- 元转分使用 `movePointRight(2)` 或等价方式并精确取整；
- 每个参与方金额按约定舍入到分，尾差必须指定归属方；
- 规则变更不影响已生成日结单，日结单保存规则和比例快照。

建议公式：

```text
销售金额（分）
- 退货金额（分）
+ 手工调整（分）
= 本次结算基数（分）

某方应结金额 = 结算基数 × 该方比例 / 100，按规则舍入
```

若净额小于等于 0：

- 不得生成负数或零元支付二维码；
- 日结单可确认为“无需付款/待下期调整”，或结转至下一周期；
- 具体状态命名由实现决定，但必须在账目上保留，不能直接丢弃。

### 5.3 扫码应付金额不要自动等同各方比例总和

第一阶段的多方分配结果主要是**应收/应付台账**。

由于实际收款人通常只有一个供应商，建议：

- 日结单记录 `base_amount_fen`、各方 `allocation_amount_fen`；
- 另设由有权限用户确认的 `pay_amount_fen`；
- 默认带入“供应商应付金额”，允许在填写原因后调整；
- 不自动把供应商、分销商、平台金额相加成一个无业务依据的扫码金额；
- 后续接入渠道分账后，再把各分配明细映射为分账指令。

必须防止未来重复结算：

```text
本期应付 = 本期应结 - 已由顾客直付/已分账/已支付金额 ± 调整
```

第一阶段若还没有顾客直付和分账数据，可先保留 `already_settled_fen` 及手工调整入口；第二阶段再自动汇总支付/分账流水。

---

## 6. 建议的数据模型（名称可微调，语义不可缺）

### 6.1 `settlement_rule` 结算规则头

至少包含：

- `id`、`tenant_id`；
- `rule_name`；
- `scope_type`：`TENANT` / `MERCHANT` / `STORE`；
- `merchant_id`、`store_id`（可空，按范围填写）；
- `base_type`：首轮仅支持 `REPORTED_TAG_AMOUNT`；
- `rounding_mode`、`residual_party_type`；
- `priority`；
- `effective_start`、`effective_end`；
- `status`；
- 审计字段。

建议规则优先级：门店 > 商家 > 租户默认。命中多条时必须按明确优先级取唯一规则，不允许叠加。

### 6.2 `settlement_rule_party` 规则参与方

至少包含：

- `id`、`tenant_id`、`rule_id`；
- `party_type`：`SUPPLIER` / `STORE` / `DISTRIBUTOR` / `PLATFORM` / `OTHER`；
- `party_id`（业务实体 ID，可空用于平台）；
- `party_name_snapshot`；
- `ratio`；
- `calc_mode`：首轮 `RATIO`，为后续固定金额/供货价预留；
- `sort_no`。

首轮应校验：同一规则内参与方不重复、比例合法、合计符合用户选择的约束。是否必须等于 100% 由业务配置决定，不建议写死。

### 6.3 `settlement_batch` 日结单

至少包含：

- `id`、`tenant_id`；
- `batch_no`（全局唯一）；
- `merchant_id`、`store_id`；
- `period_start`、`period_end`；
- `biz_date`（主结算日期）；
- `status`：`DRAFT` / `CONFIRMED` / `PAYING` / `PAID` / `CANCELLED`；
- `sale_amount_fen`、`return_amount_fen`、`adjust_amount_fen`、`base_amount_fen`；
- `allocation_total_fen`；
- `already_settled_fen`；
- `pay_amount_fen`；
- `payee_party_type`、`payee_party_id`、`payee_mch_no_snapshot`；
- `rule_id`、`rule_snapshot_json`；
- `confirm_by/time`、`paid_time`、`cancel_reason`；
- `create_time`、`update_time`。

### 6.4 `settlement_item` 结算明细/来源事件

至少包含：

- `id`、`tenant_id`、`batch_id`；
- `source_type`：`SALE` / `RETURN` / `MANUAL` / `LATE_SALE` / `LATE_RETURN`；
- `source_id`、`source_no`；
- `source_order_id`、`source_return_id`（可按实际设计保留）；
- `accounting_date`、`source_biz_date`；
- `amount_fen`（带符号）；
- `remark`；
- `create_time`。

防重要求：同一租户下同一 `source_type + source_id` 不得被两个正常结算事件重复纳入。手工调整可用独立调整单 ID 作为 `source_id`。

### 6.5 `settlement_allocation` 各方计算结果

至少包含：

- `id`、`tenant_id`、`batch_id`；
- `party_type`、`party_id`、`party_name_snapshot`；
- `ratio_snapshot`；
- `base_amount_fen`；
- `amount_fen`；
- `rounding_diff_fen`；
- `settle_status`：`RECORDED` / `PAYABLE` / `PAID` / 预留 `SPLIT`；
- `create_time`。

### 6.6 `settlement_pay_order` 日结支付单

必须独立于充值 `pay_order`：

- `id`、`tenant_id`；
- `payment_no`（系统支付单号，同时作为渠道 `out_trade_no`）；
- `batch_id`、`batch_no`；
- `provider`：`mock` / `beilaimi` / `wechat` / `alipay`；
- `channel`、`mch_no`、`app_id_ref`；
- `amount_fen`；
- `status`：`PENDING` / `SUCCESS` / `FAILED` / `CLOSED` / `UNKNOWN`；
- `code_url`、`qr_data_url` 可不持久化或按需持久化；
- `channel_transaction_no`；
- `channel_status`、`fail_code`、`fail_reason`；
- `paid_time`、`last_query_time`、`query_count`；
- `notify_event_id` 或回调幂等键；
- `create_time`、`update_time`。

约束：

- `payment_no` 全局唯一；
- 渠道交易号在同一渠道/商户下唯一；
- 同一日结单最多只能有一个有效 `PENDING` 支付尝试；重新生成前应复用旧单或关闭/标记旧单，避免用户扫两个码重复付款；
- `SUCCESS` 支付单和 `PAID` 日结单均为幂等状态。

### 6.7 收款商户映射（可简化）

至少需要维护“供应商/租户 → 支付渠道 + `mchNo`”的映射。可以是独立表 `settlement_payee_account`，也可以在明确只有一个收款方时放入结算配置。

不要把 SM2 私钥、SM4 密钥、APIv3 密钥等写入业务表或提交到 Git；凭证通过环境变量/配置中心/加密配置管理。

---

## 7. 状态机与幂等要求

### 7.1 日结单

建议：

```text
DRAFT ──确认──> CONFIRMED ──创建支付──> PAYING ──支付成功──> PAID
  │                 │                     │
  └──取消──> CANCELLED                    └──支付失败/关闭──> CONFIRMED
```

约束：

- `DRAFT` 可重新汇总/修改手工调整；
- `CONFIRMED` 后金额和比例快照不可直接编辑；如需变更，取消后重建，且不得存在有效支付单；
- `PAYING` 不允许重复确认或修改金额；
- `PAID` 为终态，不允许重算、取消或删除；
- 迟到退货/销售只能进入新的调整单或下一批次。

### 7.2 支付回调

处理顺序：

1. 验证渠道签名/解密；
2. 根据 `payment_no` 查询支付单；
3. 校验商户号、应用 ID（如适用）、币种和金额；
4. 已成功则直接返回成功，不重复入账；
5. 渠道成功但金额不符：标记异常并报警，不得自动置为已支付；
6. 同渠道交易号已绑定另一支付单：按严重数据冲突处理；
7. 在数据库事务内更新支付单和日结单，并写审计/事件记录；
8. 返回渠道要求的成功响应。

主动查单只能作为补偿，不能替代验签和金额校验。

---

## 8. 建议 API

后台接口可放在 `/fawrs/settlement`，沿用现有 R 包装、分页和 Sa-Token 权限：

```text
GET    /rules
POST   /rules
PUT    /rules/{id}
POST   /rules/{id}/enable
POST   /rules/{id}/disable

POST   /batches/preview       # 预览某日可结算金额，不落单或返回试算结果
POST   /batches/generate      # 生成 DRAFT，幂等/防重
GET    /batches/page
GET    /batches/{id}
POST   /batches/{id}/adjust   # 手工调整，仅 DRAFT
POST   /batches/{id}/confirm
POST   /batches/{id}/cancel

POST   /batches/{id}/payments # 创建/复用支付二维码
GET    /payments/{paymentNo}
POST   /payments/{paymentNo}/query # 主动查渠道
```

门店端如开放，建议：

```text
GET /store-api/settlement/batches/page
GET /store-api/settlement/batches/{id}
GET /store-api/settlement/batches/{id}/payment
```

门店端不得修改比例，也不得查看其他门店数据；是否允许门店确认账单由业务后续决定，首轮可只读。

权限标识建议：

```text
fawrs:settlement:list
fawrs:settlement:rule
fawrs:settlement:confirm
fawrs:settlement:pay
```

菜单和按钮 ID 另行分配，避免与并行任务冲突。

---

## 9. 支付适配与真实渠道边界

建议在 `settlement` 内定义独立接口，例如：

```java
SettlementPayGateway {
    CreatePaymentResult createQrPayment(...);
    PaymentQueryResult query(...);
    NotifyResult verifyAndParse(...);
}
```

配置前缀建议独立：

```text
fawrs.settlement.pay.provider=mock|disabled|beilaimi|wechat|alipay
```

第一阶段：

- 默认 `disabled` 或测试环境 `mock`；
- Mock 只能在允许模拟支付的非生产环境使用，生产必须禁用；
- 回调使用 `@SaIgnore` 等方式免登录，但**必须验证渠道签名**；优先避免修改全局 `application.yml` 的安全排除列表；
- 不修改 `fawrs.integration.pay` 的充值商户配置。

真实贝来米接入前必须确认：

1. 一个 `appId` 是否可为多个供应商/门店 `mchNo` 下单；
2. 正式 HTTPS 网关地址；
3. SM2 私钥/公钥、SM4 密钥和完整签名序列化规则；
4. `reqTime` 与示例中 `nonce` 的矛盾；
5. `channelExtra` 到底传对象还是 JSON 字符串，付款码字段是 `auth_code` 还是 `authCode`；
6. 响应 `sign`、`bizContent` 到底位于外层还是 `data`；
7. 支付通知的成功响应格式和重试频率；
8. 日结/B2B 货款扫码是否符合渠道场景、是否有限额。

真实微信/支付宝分账不属于第一阶段。微信普通商户分账还存在最大比例限制；官方文档当前写明默认最高 30%，因此“门店收款后分出 70%～90% 给供应商”不能直接假定可行。支付宝需单独确认。

---

## 10. 测试与验收标准

至少覆盖：

### 10.1 计算与防重

- 销售 1000 元、退货 100 元、调整 -20 元，基数为 88000 分；
- 同一销售单重复生成日结单不会重复计入；
- 同一退货单重复回调/重复生成不会重复计入；
- 跨日退货形成独立负数事件，不修改已支付账单；
- 迟到销售进入后续调整；
- 比例小数和尾差按规则处理，尾差归属明确；
- 净额为负或为零时不生成支付二维码。

### 10.2 状态与权限

- `DRAFT` 可调整，`CONFIRMED` 不可直接改金额；
- 已支付账单不可取消、重算或删除；
- 门店 A 不能查询门店 B 的日结单；
- 商家只能查看名下门店；
- 后台用户不能通过请求参数跨租户访问；
- 无权限用户不能配置比例或确认付款。

### 10.3 支付幂等

- 重复支付回调不重复更新；
- 回调金额与应付不一致时不能置为支付成功；
- 未知支付单、错误签名、重复渠道交易号均有明确处理；
- 支付成功但日结单更新失败时事务回滚/可安全重试；
- 主动查单与回调同时到达不会产生重复入账；
- 日结支付成功不会增加 SaaS 充值件数，也不会生成领奖转账。

建议新增 `SettlementFlowIntegrationTest`、`SettlementPaymentIntegrationTest` 和必要的纯单元测试；测试 SQL 使用独立清理脚本，不清理其他任务的数据。

---

## 11. 文档与交付要求

完成后向用户和并行 Agent 报告：

1. 实际修改的文件清单；
2. 新迁移版本和菜单 ID；
3. 新增表、状态和接口；
4. 测试命令及结果；
5. 是否修改了公共配置/安全排除；
6. 哪些能力仍是 Mock，哪些真实凭证尚未配置；
7. 未解决的业务口径和渠道问题。

不要只写“已完成支付”：必须明确是 Mock、扫码下单、回调成功，还是已经完成真实渠道验证。

---

## 12. 尚待用户确认的业务问题

不影响第一阶段表结构和 Mock 开发，但真实上线前必须确认：

1. 当前 `tenant_id` 与“供应商”是否始终一一对应；若不是，需要独立供应商主体映射；
2. 日结收款方是租户供应商、某个厂家，还是具体门店；
3. 门店是否需要在付款前手动确认账单，还是供应商确认后即可收款；
4. 第一期比例具体有哪些参与方，是否要求合计 100%；
5. 结算基数是否接受“吊牌价 - 退货”作为过渡口径；
6. 顾客直付供应商、已分账金额如何回传并冲减日结应付；
7. 已支付后退货是在下一期抵扣，还是必须发起在线退款；
8. 分销商是企业、个体户还是个人，后续能否成为支付渠道接收方；
9. 门店日结扫码使用微信、支付宝、聚合码还是门店主扫/被扫；
10. 支付手续费、提现费和渠道费率由谁承担。

---

## 13. 后续第二、三阶段预告（本轮不要提前实现）

### 第二阶段：真实日结收款

- 接入已确认的贝来米/微信/支付宝扫码支付；
- 增加主动查单任务、对账和异常处理；
- 门店端日结单与二维码页面；
- 顾客直付/供应商直付流水与日结冲抵；
- 视需要增加实收金额、优惠分摊和 POS/ERP 支付流水关联。

### 第三阶段：渠道自动分账

前提是支付机构明确支持：

- 分账接收方进件/绑定；
- 原支付订单分账标记；
- 分账请求、查询、重试、回退和解冻；
- 部分退款与分账资金回退；
- 分账对账；
- 高比例分出、多接收方和 B2B 日结场景获得渠道批准。

若普通分账比例不足，优先评估：

- 顾客直接付给供应商，再由供应商分出店铺/分销商佣金；
- 微信服务商/电商平台类方案、支付宝平台结算方案；
- 银行或持牌支付机构的担保结算/分账方案。

---

## 14. 可直接交给另一个 Agent 的启动提示词

```text
请阅读 docs/superpowers/specs/2026-12-28-daily-settlement-payment-development-report.md，
并严格按其中“第一阶段”和“并行 Agent 硬约束”执行。

本轮目标：新增独立 settlement 域，完成按门店/日汇总销售与退货、比例台账、日结单状态机、
独立 settlement_pay_order、Mock 扫码支付与回调/查单幂等、权限和测试。
不得修改销售上报、SaaS 充值 pay_order/PayService、领奖转账、企微 WXBizMsgCrypt、deploy 脚本，
不得回滚或提交当前工作区已有无关改动，不得实现真实自动分账。

开始前先执行 git status --short 并检查 server/script/sql/fawrs/V*.sql，
报告你计划新增/修改的文件、拟占用的迁移版本和菜单 ID；如发现已有并行任务占用，先停下来协调。
完成后报告测试结果、迁移版本、接口清单和仍需用户确认的问题。
```
