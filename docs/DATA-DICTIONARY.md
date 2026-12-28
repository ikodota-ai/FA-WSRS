# FA-WSRS 数据字典（业务表）

> 生成自开发库 `fawrs`（MySQL 5.7），随 V1-V37 迁移脚本持续演进；增量字段见各版本升级说明，框架表（sys_*）见 RuoYi-Vue-Plus 官方文档。

## 组织域

### `factory` 厂家/品牌方

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| name | varchar(128) | NO |  |  | 厂家名称 |
| contact | varchar(64) | YES |  |  | 联系人 |
| phone | varchar(32) | YES |  |  | 联系电话 |
| status | char(1) | YES |  | 0 | 状态（0正常 1停用） |
| login_tenant_id | varchar(20) | YES |  |  | 厂家登录租户id |
| remark | varchar(500) | YES |  |  | 备注 |
| create_time | datetime | YES |  |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |

### V36 溯源码销售周期、逐码退货与售后审计

执行 V36 前先运行 `deploy/qrcode-v36-preflight.sql`。迁移只依据已有销售关联建立历史基线周期，不重置码状态，不批量重新激活历史异常码。

**`qrcode_code_cycle`（每码每轮销售）**

| 字段 | 类型 | 说明 |
|---|---|---|
| id | bigint | 周期 ID |
| tenant_id | varchar(20) | 租户 ID |
| code_id | bigint | 溯源码 ID |
| cycle_no | int | 同一码内从 1 递增的轮次；唯一键 `(code_id, cycle_no)` |
| order_id / order_item_id / order_qrcode_id | bigint | 本轮销售单、明细和销售码关联；`order_qrcode_id` 唯一 |
| status | varchar(16) | `REPORTED` / `CLAIMED` / `RETURNED` |
| reward_outcome | varchar(16) | `NONE` / `FAILED` / `SUCCESS` |
| report_salesperson_id | bigint | 唯一领奖归属/上报店员；与一单多业绩店员区分 |
| report_merchant_id / report_store_id | bigint | 上报时商家、门店快照 |
| report_operator_type / report_operator_id / report_operator_name | varchar | 实际提交人类型与快照 |
| report_time | datetime | 本轮上报时间 |
| return_id / return_order_no / return_time | bigint/varchar/datetime | 本轮退货信息 |
| baseline_flag | char(1) | `1` 表示 V36 回填的历史基线周期；新周期为 `0` |
| create_time / update_time | datetime | 创建、更新时间 |

**`sale_return_code`（退货单与具体周期关系）**

字段包括 `id`、`tenant_id`、`return_id`、`return_item_id`、`order_id`、`order_item_id`、`code_id`、`cycle_id`、`unique_value`、`create_time`。`cycle_id` 唯一，保证同一销售周期最多进入一次精确退货；查询索引覆盖 `(tenant_id, return_id)` 与 `code_id`。

**`qrcode_code_operation_log`（人工处理审计）**

字段包括 `id`、`tenant_id`、`code_id`、`cycle_id`、`action`、`reason`、`operator_id`、`operator_name`、`create_time`。`MANUAL_REACTIVATE` 仅用于后台人工重新激活符合条件的历史异常码，原因必填 5–500 字。

**既有表新增周期字段**

- `qrcode_unique_code.current_cycle_id`：当前权威销售周期；码主表原状态字段保留用于兼容。
- `qrcode_payment_order.cycle_id`、`qrcode_claim_log.cycle_id`、`qrcode_add_intent.cycle_id`、`qrcode_scan_log.cycle_id`：将支付、领取、加微和扫码事件隔离到具体销售轮次。

V36 同时把菜单 `9006` 调整为“售后中心”，新增 `900601`（导出）和 `900602`（处理），并补充企业套餐及现有角色授权。历史无码退货不生成虚构的 `sale_return_code`，售后页以 `legacyQuantity=true` 的数量汇总行展示。

### V37 售后风险中心

执行 V37 前先运行 `deploy/qrcode-v37-preflight.sql`。V37 新增以下六表，不改动历史订单、支付或退货记录：

| 表 | 用途与关键约束 |
|---|---|
| `qrcode_risk_config` | 企业级规则，`tenant_id` 唯一；保存码/店员/门店的启用状态、1–100 阈值、0–365 天窗口、动作快照及通知升级配置 |
| `qrcode_risk_recipient` | 通知负责人；保存姓名、企微 userid、公众号 openid、手机号、通道 CSV 和启停状态。仅管理接口可见完整目标 |
| `qrcode_risk_event` | 每轮成功领奖后退货一条；`uk_qre_cycle(cycle_id)` 保证同一销售周期不重复计险，保存码、店员、商家、门店、订单、退货和支付证据 |
| `qrcode_risk_alert` | 维度预警；`open_key` 在 OPEN 时为 `tenant:type:target`，全局唯一，解除时显式置 `NULL`；`token_hash` 为 SHA-256，`uk_qra_token_hash` 唯一，不保存随机 token 原文 |
| `qrcode_risk_action` | 创建、追加、解除、生成链接等审计；保存操作人类型、名称、IP、UA 和时间。公开手机页不返回该表 |
| `qrcode_risk_delivery` | 逐负责人逐通道投递结果；`target` 仅后台脱敏展示，错误信息截断保存，短信升级以 `escalation=1` 标记 |

风险事件通过 `code_alert_id/staff_alert_id/store_alert_id` 分别归属三个维度的预警。解除只改变预警状态和对应拦截，不删除事件、支付单或退货单。菜单 `9015` 为风险中心，`901501/901502/901503` 分别对应处理、规则配置和负责人管理；仅企业 `admin` 与套餐 `900001` 自动补权。

### `factory_tenant` 厂家-批发商关联

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| factory_id | bigint(20) | NO | MUL |  | 厂家id |
| tenant_id | varchar(20) | NO | UNI |  | 批发商租户id |
| create_time | datetime | YES |  |  | 创建时间 |

### `merchant` 商家/客户

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 租户id |
| code | varchar(32) | NO | UNI |  | 商家编码 |
| username | varchar(80) | YES | UNI | NULL | 老板登录账号；新账号=前缀@商家编号，NULL=老账号按编码登录 |
| name | varchar(128) | NO |  |  | 商家名称 |
| contact | varchar(64) | YES |  |  | 联系人 |
| phone | varchar(32) | YES |  |  | 联系电话 |
| password | varchar(100) | NO |  |  | 登录密码(bcrypt) |
| account_salesperson_id | bigint(20) | YES |  |  | 店长账号上报时的默认领奖归属店员（V35；只能由专用接口维护） |
| failed_attempts | int(11) | YES |  | 0 | 连续失败次数 |
| locked_until | datetime | YES |  |  | 锁定至 |
| status | char(1) | YES |  | 0 | 状态（0正常 1停用） |
| remark | varchar(500) | YES |  |  | 备注 |
| create_time | datetime | YES |  |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |

### `store` 门店

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 租户id |
| merchant_id | bigint(20) | NO | MUL |  | 所属商家id |
| code | varchar(32) | NO | UNI |  | 门店编码 |
| name | varchar(128) | NO |  |  | 门店名称 |
| province | varchar(32) | YES |  |  | 省 |
| city | varchar(32) | YES |  |  | 市 |
| district | varchar(32) | YES |  |  | 区县 |
| address | varchar(255) | YES |  |  | 详细地址 |
| lng | decimal(10,6) | YES |  |  | 经度 |
| lat | decimal(10,6) | YES |  |  | 纬度 |
| password | varchar(100) | NO |  |  | 登录密码(bcrypt) |
| failed_attempts | int(11) | YES |  | 0 | 连续失败次数 |
| locked_until | datetime | YES |  |  | 锁定至 |
| status | char(1) | YES |  | 0 | 状态（0正常 1停用） |
| create_time | datetime | YES |  |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |

### `salesperson` 店员/营业员

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO |  |  | 租户id |
| store_id | bigint(20) | NO | MUL |  | 所属门店id |
| name | varchar(64) | NO |  |  | 姓名 |
| wecom_userid | varchar(128) | YES |  |  | 企业微信成员 userid，用于当前领奖员工关系校验（V35） |
| wecom_qr_url | varchar(512) | YES |  |  | 员工专属“联系我”二维码兜底地址（V35） |
| password | varchar(100) | YES |  |  | 店员密码(bcrypt，空=不可登录) |
| is_default | char(1) | YES |  | 0 | 是否默认店员（0否 1是） |
| failed_attempts | int(11) | YES |  | 0 | 连续失败次数 |
| locked_until | datetime | YES |  |  | 锁定至 |
| status | char(1) | YES |  | 0 | 状态（0正常 1停用） |
| create_time | datetime | YES |  |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |

## 商品域

### `product` 商品(款)

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 租户id |
| code | varchar(64) | NO |  |  | 货号 |
| name | varchar(128) | NO |  |  | 款名 |
| category | varchar(64) | YES |  |  | 大类 |
| subcategory | varchar(64) | NO |  | '' | 小类 |
| brand | varchar(64) | NO |  | '' | 品牌 |
| year | varchar(16) | YES |  |  | 年份 |
| season | varchar(16) | YES |  |  | 季节 |
| series | varchar(64) | NO |  | '' | 系列 |
| wave | varchar(64) | NO |  | '' | 波段 |
| gender | varchar(16) | YES |  |  | 性别 |
| fabric | varchar(128) | YES |  |  | 面料 |
| supplier | varchar(128) | YES |  |  | 供应商 |
| retail_price | decimal(12,2) | NO |  | 0.00 | 吊牌价 |
| source | varchar(10) | YES |  | manual | 来源(manual手工/excel/ocr/erp) |
| status | char(1) | YES |  | 0 | 状态（0正常 1停用） |
| remark | varchar(500) | YES |  |  | 备注 |
| create_time | datetime | YES |  |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |

唯一键 `uk_product_tenant_brand_code (tenant_id, brand, code)`：同一企业内按品牌+货号识别商品；同货号可属于不同品牌或不同企业。

### `product_sku` 商品SKU(色码)

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 租户id |
| product_id | bigint(20) | NO | MUL |  | 商品id |
| color_code | varchar(32) | NO |  |  | 颜色编码 |
| color_name | varchar(64) | NO |  |  | 颜色名称 |
| size_code | varchar(32) | NO |  |  | 尺码编码 |
| size_name | varchar(64) | NO |  |  | 尺码名称 |
| sku_code | varchar(64) | YES |  |  | SKU编码 |
| status | char(1) | YES |  | 0 | 状态（0正常 1停用） |
| create_time | datetime | YES |  |  | 创建时间 |

### `sku_barcode` SKU条码

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 租户id |
| sku_id | bigint(20) | NO | MUL |  | SKU id |
| barcode | varchar(64) | NO |  |  | 条码 |
| barcode_type | varchar(10) | YES |  | code128 | 码制(code128/ean13) |
| is_primary | char(1) | YES |  | 0 | 是否主条码 |
| create_time | datetime | YES |  |  | 创建时间 |

### `product_image` 

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|

## 销售域

### `sale_order` 销售单

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 租户id |
| store_id | bigint(20) | NO | MUL |  | 门店id |
| merchant_id | bigint(20) | NO |  |  | 商家id(冗余) |
| order_no | varchar(32) | NO | UNI |  | 单号 |
| request_id | varchar(64) | NO |  |  | 幂等键(客户端生成) |
| status | varchar(20) | NO |  | submitted | 状态(submitted/partial_returned/voided) |
| source | varchar(10) | NO |  | scan | 来源(scan/ocr) |
| total_qty | int(11) | NO |  | 0 | 总件数 |
| total_amount | decimal(12,2) | NO |  | 0.00 | 总金额(吊牌价口径) |
| returned_qty | int(11) | NO |  | 0 | 已退总件数 |
| biz_date | date | NO |  |  | 业务日期 |
| erp_sync_status | varchar(10) | YES |  | none | ERP同步(none/pending/success/error) |
| remark | varchar(500) | YES |  |  | 备注 |
| create_time | datetime | YES |  |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |

### `sale_order_item` 销售明细

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO |  |  | 租户id |
| order_id | bigint(20) | NO | MUL |  | 销售单id |
| sku_id | bigint(20) | NO |  |  | SKU id |
| barcode | varchar(64) | NO |  |  | 条码快照 |
| product_code | varchar(64) | NO |  |  | 货号快照 |
| product_name | varchar(128) | NO |  |  | 款名快照 |
| color_name | varchar(64) | NO |  |  | 颜色快照 |
| size_name | varchar(64) | NO |  |  | 尺码快照 |
| qty | int(11) | NO |  |  | 数量 |
| returned_qty | int(11) | NO |  | 0 | 已退数量 |
| unit_price | decimal(12,2) | NO |  |  | 吊牌价快照 |
| amount | decimal(12,2) | NO |  |  | 金额(qty*unit_price) |

### `sale_order_salesperson` 销售单-店员

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO |  |  | 租户id |
| order_id | bigint(20) | NO | MUL |  | 销售单id |
| salesperson_id | bigint(20) | NO |  |  | 店员id |
| salesperson_name | varchar(64) | NO |  |  | 店员姓名快照 |

### `sale_return_order` 退货单

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 租户id |
| order_id | bigint(20) | NO |  |  | 原销售单id |
| return_no | varchar(32) | NO | UNI |  | 退货单号 |
| request_id | varchar(64) | NO |  |  | 幂等键(客户端生成) |
| type | varchar(10) | NO |  |  | 类型(partial部分退/void整单作废) |
| total_qty | int(11) | NO |  | 0 | 退货总件数 |
| total_amount | decimal(12,2) | NO |  | 0.00 | 退货总金额 |
| reason | varchar(255) | YES |  |  | 退货原因 |
| erp_sync_status | varchar(10) | YES |  | none | ERP同步(none/pending/success/error) |
| create_time | datetime | YES |  |  | 创建时间 |

### `sale_return_item` 退货明细

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 租户id |
| return_id | bigint(20) | NO |  |  | 退货单id |
| order_item_id | bigint(20) | NO |  |  | 原销售明细id |
| sku_id | bigint(20) | NO |  |  | SKU id(快照) |
| barcode | varchar(64) | NO |  |  | 条码快照 |
| product_code | varchar(64) | NO |  |  | 货号快照 |
| product_name | varchar(128) | NO |  |  | 款名快照 |
| color_name | varchar(64) | NO |  |  | 颜色快照 |
| size_name | varchar(64) | NO |  |  | 尺码快照 |
| qty | int(11) | NO |  |  | 退货数量 |
| amount | decimal(12,2) | NO |  |  | 退货金额(qty*unit_price) |

## 计费域

### `tenant_account` 租户计费账户

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | UNI |  | 租户id |
| balance | int(11) | NO |  | 0 | 件数余额 |
| version | int(11) | NO |  | 0 | 乐观锁版本号 |
| create_time | datetime | YES |  |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |

### `billing_flow` 计费流水

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 租户id |
| request_id | varchar(64) | NO |  |  | 幂等键(业务侧唯一) |
| biz_type | varchar(20) | NO |  |  | 业务类型(sale销售扣费/return退货退回/recharge_online在线充值/recharge_manual手动充值/recharge_factory厂家代充) |
| biz_no | varchar(40) | YES |  |  | 关联单号 |
| change_qty | int(11) | NO |  |  | 变动件数(扣为负/增为正) |
| balance_after | int(11) | NO |  |  | 变动后余额快照 |
| operator | varchar(64) | YES |  |  | 操作人(手动充值审计) |
| remark | varchar(255) | YES |  |  | 备注 |
| create_time | datetime | YES |  |  | 创建时间 |

### `tenant_billing_config` 租户计费参数

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | UNI |  | 租户id |
| price_per_item | decimal(10,4) | NO |  | 0.0500 | 单价(元/件，展示用) |
| overdraft_limit | int(11) | NO |  | 0 | 欠费额度(件) |
| block_on_overdraft | char(1) | NO |  | 0 | 欠费拦截开关(0只提醒不中断) |
| alert_threshold | int(11) | NO |  | 100 | 余额提醒阈值(件) |
| factory_id | bigint(20) | YES |  |  | 关联厂家id(有厂家时由厂家代付) |
| create_time | datetime | YES |  |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |

### `fawrs_platform_config` FA-WSRS 平台配置

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| config_key | varchar(64) | NO | PRI |  | 配置键 |
| config_value | varchar(512) | YES |  |  | 配置值 |
| remark | varchar(255) | YES |  |  | 说明 |
| update_time | datetime | YES |  |  | 更新时间 |

### `recharge_package` 充值档位

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| name | varchar(64) | NO |  |  | 档位名称 |
| buy_qty | int(11) | NO |  |  | 购买件数 |
| gift_qty | int(11) | NO |  | 0 | 赠送件数 |
| price | decimal(10,2) | NO |  |  | 售价(元) |
| sort | int(11) | NO |  | 0 | 排序 |
| status | char(1) | NO |  | 0 | 状态(0上架/1下架) |
| create_time | datetime | YES |  |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |

### `pay_order` 支付订单

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 租户id |
| order_no | varchar(40) | NO | UNI |  | 支付单号 |
| package_id | bigint(20) | NO |  |  | 档位id(快照) |
| package_name | varchar(64) | NO |  |  | 档位名称快照 |
| buy_qty | int(11) | NO |  |  | 购买件数 |
| gift_qty | int(11) | NO |  | 0 | 赠送件数 |
| amount | int(11) | NO |  |  | 金额(分) |
| payer_type | varchar(10) | NO |  | tenant | 付款方(tenant租户自付/factory厂家代付) |
| payer_factory_id | bigint(20) | YES |  |  | 代付厂家id |
| status | varchar(10) | NO |  | pending | 状态(pending待支付/paid已支付/closed已关闭) |
| transaction_id | varchar(64) | YES | UNI |  | 微信支付单号(到账幂等) |
| code_url | varchar(255) | YES |  |  | Native 二维码链接 |
| paid_time | datetime | YES |  |  | 支付完成时间 |
| create_time | datetime | YES |  |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |

## ERP 对接域

### `tenant_erp_config` 租户ERP对接配置

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | UNI |  | 租户id |
| erp_type | varchar(20) | NO |  | http | 适配器类型(demo进程内演示/http通用HTTP JSON) |
| base_url | varchar(255) | YES |  |  | ERP 服务地址(http类型) |
| app_key | varchar(64) | YES |  |  | AppKey |
| app_secret_enc | varchar(512) | YES |  |  | AppSecret(AES加密) |
| status | char(1) | YES |  | 1 | 启用状态(0启用 1停用) |
| last_test_time | datetime | YES |  |  | 最近测试时间 |
| remark | varchar(500) | YES |  |  | 备注 |
| create_time | datetime | YES |  |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |

### `erp_sync_log` ERP同步日志

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 租户id |
| doc_type | varchar(10) | NO | MUL |  | 单据类型(sale销售单/return退货单) |
| doc_id | bigint(20) | NO |  |  | 单据id |
| doc_no | varchar(40) | NO |  |  | 单据编号 |
| status | varchar(10) | NO |  | pending | 状态(pending待推送/success成功/error失败) |
| retry_count | int(11) | YES |  | 0 | 已重试次数 |
| erp_doc_no | varchar(64) | YES |  |  | ERP 回写单号 |
| request_payload | text | YES |  |  | 请求报文 |
| response_payload | text | YES |  |  | 响应报文 |
| error_msg | varchar(2000) | YES |  |  | 失败原因 |
| create_time | datetime | YES | MUL |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |

## 通知域

### `notify_log` 通知发送日志

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 租户id |
| scene | varchar(30) | NO |  |  | 场景(low_balance余额不足/recharge_success充值成功/arrears欠费) |
| channel | varchar(20) | NO |  |  | 通道(wechat_mp公众号模板消息/aliyun_sms阿里云短信) |
| target | varchar(128) | NO |  |  | 触达对象(openid/手机号) |
| template_code | varchar(64) | YES |  |  | 通道模板编码(短信模板码/公众号模板ID) |
| params | varchar(1024) | YES |  |  | 模板变量JSON |
| status | char(1) | NO | MUL | 0 | 状态(0成功 1失败) |
| error | varchar(500) | YES |  |  | 失败原因 |
| retry_count | int(11) | NO |  | 0 | 重发次数 |
| create_time | datetime | YES |  |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |

### `tenant_notify` 租户通知接收人

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | UNI |  | 租户id |
| notify_openid | varchar(128) | YES |  |  | 公众号接收openid |
| notify_phone | varchar(20) | YES |  |  | 短信接收手机号 |
| create_time | datetime | YES |  |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |

## 代发域

### `tenant_brand` 租户品牌配置

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | UNI |  | 租户id |
| brand_name | varchar(64) | NO |  |  | 品牌名称 |
| logo | varchar(255) | YES |  |  | 品牌Logo URL |
| theme_color | varchar(16) | YES |  | #409EFF | 主题色 |
| create_time | datetime | YES |  |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |

### `wechat_open_authorizer` 微信第三方平台授权方

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | UNI |  | 租户id |
| authorizer_appid | varchar(40) | NO |  |  | 授权方小程序appid |
| access_token | varchar(512) | YES |  |  | authorizer_access_token(AES) |
| refresh_token | varchar(512) | YES |  |  | authorizer_refresh_token(AES) |
| func_info | varchar(500) | YES |  |  | 权限集(JSON) |
| status | char(1) | NO |  | 0 | 状态(0已授权 1已取消) |
| auth_time | datetime | YES |  |  | 授权时间 |
| create_time | datetime | YES |  |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |

### `wechat_open_release` 小程序代发布流水线

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 租户id |
| template_id | varchar(40) | YES |  |  | 模板库模板ID |
| draft_id | varchar(40) | YES |  |  | 草稿ID |
| version | varchar(20) | YES |  |  | 版本号(如 1.0.0) |
| status | varchar(20) | NO |  | draft | 状态(draft草稿/auditing审核中/rejected已驳回/released已发布) |
| ext_json | text | YES |  |  | 渲染后的 ext.json |
| audit_id | varchar(40) | YES |  |  | 审核单ID |
| reject_reason | varchar(255) | YES |  |  | 驳回原因 |
| release_time | datetime | YES |  |  | 发布时间 |
| create_time | datetime | YES |  |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |

### `qrcode_activity` 活码活动

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 租户id（行属主企业） |
| name | varchar(100) | NO |  |  | 活动名称 |
| status | varchar(1) | NO |  | 0 | 状态（0草稿/1启用/2停用/3结束） |
| claim_enabled | char(1) | NO |  | 1 | V31 是否启用领奖；0 时 reward_rule 为空且公开页仅溯源 |
| wecom_staff_check | char(1) | NO |  | 0 | 是否校验顾客添加本次领奖归属员工（V35，0否1是） |
| mall_mode | varchar(16) | NO |  | OFF | 商城分销检查；V35 仅允许 OFF，SHADOW/STRICT/LOOSE 为后续版本预留 |
| claim_start_time | datetime | YES |  |  | 领奖开始时间 |
| claim_end_time | datetime | YES |  |  | 领奖结束时间 |
| reward_rule | varchar(500) | YES |  |  | 红包规则JSON；V32 为 `{"type":"pool","quantityMode":"auto/manual"}`；V31 关闭领奖时为 NULL |
| per_user_limit | int(11) | NO |  | 1 | 每用户每活动限领次数 |
| budget_limit_fen | bigint(20) | NO |  | 0 | 预算上限（分，0=不限） |
| budget_used_fen | bigint(20) | NO |  | 0 | 已发放累计（分，发放时原子累加） |
| merchant_scope | varchar(500) | YES |  |  | 适用商家（空=名下全部；否则商家id逗号分隔） |
| trace_config | varchar(500) | YES |  |  | 溯源展示开关JSON（brand/merchant/store/reportTime） |
| remark | varchar(500) | YES |  |  | 备注 |
| create_by | bigint(20) | YES |  |  | 创建者 |
| create_time | datetime | YES |  |  | 创建时间 |
| update_by | bigint(20) | YES |  |  | 更新者 |
| update_time | datetime | YES |  |  | 更新时间 |
| del_flag | char(1) | YES |  | 0 | 删除标志（0存在/2删除） |

### `qrcode_batch` 活码批次

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 租户id（行属主企业） |
| activity_id | bigint(20) | NO |  |  | 所属活动 |
| batch_name | varchar(100) | NO |  |  | 批次号名称 |
| source_file | varchar(255) | YES |  |  | 源文件名 |
| generate_mode | varchar(10) | NO |  | excel | 生成方式（excel/sku） |
| trace_enabled | char(1) | NO |  | 1 | V31 是否生成溯源码；历史批次为 1 |
| item_enabled | char(1) | NO |  | 0 | V31 是否生成企业单件码 |
| total_rows | int(11) | NO |  | 0 | 总行数 |
| total_quantity | int(11) | NO |  | 0 | 商品件数；双模式不翻倍 |
| success_rows | int(11) | NO |  | 0 | 成功数 |
| fail_rows | int(11) | NO |  | 0 | 失败数 |
| fail_detail | text | YES |  |  | 失败明细JSON（行号+原因） |
| create_by | bigint(20) | YES |  |  | 创建者（操作人） |
| create_time | datetime | YES |  |  | 创建时间 |

### `qrcode_unique_code` 商品码（V31 起可同时含溯源码与单件码）

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 租户id（行属主企业） |
| unique_value | varchar(64) | YES | UNI |  | 平台溯源码（前缀+全局序号，全平台唯一）；仅单件码时为 NULL |
| barcode | varchar(64) | NO |  |  | 厂家条码快照，仅用于商品识别/兼容 |
| item_code | varchar(96) | YES | UNI(tenant_id,item_code) |  | V31 企业单件码 `{barcode}-{序号}`；不参与公开领奖 |
| item_seq_num | bigint(20) | YES | MUL |  | 企业+条码维度的单件序号 |
| item_seq_len | int(11) | YES |  |  | 单件序号实际展示长度（超位扩位） |
| product_id | bigint(20) | YES | MUL |  | 商品 ID（V27 后新码必填） |
| sku_id | bigint(20) | YES | MUL |  | SKU ID（V27 后新码必填） |
| batch_item_id | bigint(20) | YES | MUL |  | 批次 SKU 明细 ID |
| seq_num | bigint(20) | YES |  |  | 溯源全局顺序号；仅单件码时为 NULL |
| seq_len | int(11) | YES |  |  | 溯源展示序号位数；仅单件码时为 NULL |
| activity_id | bigint(20) | NO |  |  | 所属活动 |
| batch_id | bigint(20) | NO |  |  | 所属批次 |
| status | varchar(1) | NO |  | 0 | 状态（0未上报/1已上报/2已领奖） |
| report_order_no | varchar(32) | YES |  |  | 上报销售单号 |
| report_time | datetime | YES |  |  | 上报时间 |
| claim_user | varchar(128) | YES |  |  | 领奖人标识（脱敏） |
| claim_amount | int(11) | YES |  |  | 领奖金额（分） |
| claim_time | datetime | YES |  |  | 领奖时间 |
| claim_inflight_no | varchar(32) | YES | MUL |  | 发放锁：当前原商户单号 |
| claim_bind_id | bigint(20) | YES |  |  | 本次领奖企微绑定 ID |
| claim_salesperson_id | bigint(20) | YES | MUL |  | 本次销售上报确定的领奖归属店员 ID（V35） |
| claim_owner_source | varchar(20) | YES |  |  | SELF/STORE_DEFAULT/SELECTED/BACKFILL/MANUAL_FIX（V35） |
| claim_owner_assigned_by | bigint(20) | YES |  |  | 归属补录/改派操作人 ID（V35） |
| claim_owner_assigned_time | datetime | YES |  |  | 归属分配时间（V35） |
| create_time | datetime | YES |  |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |

### `qrcode_item_sequence` 企业单件码发号序列（V31）

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | UNI(tenant_id,barcode) |  | 企业 ID |
| barcode | varchar(64) | NO | UNI(tenant_id,barcode) |  | 厂家条码 |
| current_value | bigint(20) | NO |  | 0 | 当前已分配最大单件序号；原子 `LAST_INSERT_ID` 取区间 |
| update_time | datetime | YES |  |  | 更新时间 |

### `qrcode_trace_sequence` 全局溯源码发号序列

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | tinyint | NO | PRI | 1 | 固定单行 |
| current_value | bigint(20) | NO |  | 0 | 已分配的最大全局序号 |
| update_time | datetime | YES |  |  | 更新时间 |

### `qrcode_batch_item` 批次 SKU 发码明细

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 企业 ID |
| batch_id | bigint(20) | NO | MUL |  | 批次 ID |
| activity_id | bigint(20) | NO |  |  | 活动 ID |
| product_id | bigint(20) | NO |  |  | 商品 ID |
| sku_id | bigint(20) | NO | MUL |  | SKU ID |
| barcode_snapshot | varchar(64) | NO |  |  | 厂家主条码快照 |
| product_snapshot | json | NO |  |  | 品牌/货号/品名/颜色/尺码/吊牌价等打印快照 |
| quantity | int(11) | NO |  |  | 生成数量 |
| seq_len | int(11) | YES |  |  | 溯源序号展示位数；仅单件码为空 |
| seq_start | bigint(20) | YES |  |  | 溯源全局起始序号；仅单件码为空 |
| seq_end | bigint(20) | YES |  |  | 溯源全局结束序号；仅单件码为空 |
| item_seq_len | int(11) | YES |  |  | V31 单件序号展示位数 |
| item_seq_start | bigint(20) | YES |  |  | V31 企业条码序号起始 |
| item_seq_end | bigint(20) | YES |  |  | V31 企业条码序号结束 |
| create_time | datetime | YES |  |  | 创建时间 |

### `qrcode_print_template` 单列标签打印模板

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 企业 ID |
| name | varchar(100) | NO |  |  | 模板名称 |
| width_mm | decimal(6,2) | NO |  | 40.00 | 标签宽度（15~100mm） |
| height_mm | decimal(6,2) | NO |  | 30.00 | 标签高度（15~100mm） |
| margin_mm | decimal(5,2) | NO |  | 2.00 | 页边距 |
| qr_size_mm | decimal(6,2) | NO |  | 18.00 | 二维码边长 |
| layout | varchar(20) | NO |  | qr_left | 布局（qr_left/qr_top） |
| font_size_pt | decimal(4,1) | NO |  | 7.0 | 正文字号 |
| show_fields | varchar(500) | NO |  |  | JSON 字段数组 |
| design_json | mediumtext | YES |  |  | V30 可视化布局 JSON：`version/elements[]`，元素含 `id/type/x/y/w/h/fontSizePt/bold/align/showLabel`；空值回退旧版 flex 布局 |
| footer_text | varchar(200) | YES |  |  | 底部文案 |
| is_default | char(1) | NO |  | 0 | 是否默认（同企业至多一个） |
| create_by/create_time/update_by/update_time |  | YES |  |  | 审计字段 |

### `qrcode_scan_log` 活码扫码记录

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 租户id（行属主企业） |
| code_id | bigint(20) | YES |  |  | 匹配的唯一码id（非法码为空） |
| unique_value | varchar(64) | YES |  |  | 唯一值（解析成功时） |
| raw_value | varchar(500) | YES |  |  | 扫码原始串 |
| scene | varchar(20) | NO |  |  | 场景（store_report报销售/claim领奖页） |
| result | varchar(10) | NO |  |  | 结果（normal/abnormal） |
| reason | varchar(255) | YES |  |  | 异常原因 |
| scanner_type | varchar(20) | YES |  |  | 扫码人类型（staff店员/store门店/merchant商家/anonymous匿名/wework企微用户） |
| scanner_id | varchar(64) | YES |  |  | 扫码人标识（店员id/企微external_userid脱敏） |
| ip | varchar(64) | YES |  |  | IP |
| user_agent | varchar(500) | YES |  |  | UA |
| create_time | datetime | YES |  |  | 创建时间 |

### `qrcode_prize` 活动奖项与库存（V32）

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 奖项 ID |
| tenant_id | varchar(20) | NO | MUL |  | 企业 ID |
| activity_id | bigint(20) | NO | MUL |  | 活动 ID |
| name | varchar(64) | NO |  |  | 奖项名称 |
| amount_type | varchar(10) | NO |  |  | fixed 固定金额 / random 随机区间 |
| amount_fen | int(11) | YES |  |  | 固定金额（分） |
| min_fen/max_fen | int(11) | YES |  |  | 随机金额上下限（分） |
| probability_bp | int(11) | NO |  | 0 | 概率（万分比）；普通奖项合计≤10000，保底为0并承接剩余概率 |
| total_qty | int(11) | NO |  | 0 | 总份数；auto 模式保底份数由码量自动重算 |
| occupied_qty | int(11) | NO |  | 0 | 已预占份数；成功/处理中/未知占用，明确失败释放 |
| is_fallback | char(1) | NO |  | 0 | 是否保底奖；每活动恰好一个 |
| status | char(1) | NO |  | 0 | 0正常/1停用；保底奖不可停用 |
| sort_no | int(11) | NO |  | 0 | 抽奖区间顺序 |
| create_time/update_time | datetime | YES |  |  | 创建/更新时间 |

### `qrcode_claim_log` 活码领取记录

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 租户id（行属主企业） |
| code_id | bigint(20) | NO | MUL |  | 唯一码id |
| unique_value | varchar(64) | NO |  |  | 唯一值 |
| activity_id | bigint(20) | NO |  |  | 所属活动 |
| external_userid | varchar(128) | YES |  |  | 企微 external_userid（脱敏） |
| claim_salesperson_id | bigint(20) | YES | MUL |  | 本次领取时的归属店员 ID（V35） |
| wecom_staff_result | varchar(32) | YES |  |  | 当前员工企微校验结果，如 DISABLED/PASS/NOT_FOLLOWING/OWNER_MISSING（V35） |
| amount_fen | int(11) | YES |  |  | 金额（分，V17 起可空：失败留痕无金额） |
| prize_id | bigint(20) | YES |  |  | 奖项 ID 快照（V32） |
| prize_name | varchar(64) | YES |  |  | 奖项名称快照（V32） |
| channel | varchar(20) | YES |  |  | 发放通道（wework_redpack/wx_transfer/mock，V17 起可空） |
| channel_order_no | varchar(128) | YES |  |  | 通道单号 |
| status | varchar(1) | NO |  |  | 状态（0成功/1失败） |
| fail_reason | varchar(255) | YES |  |  | 失败原因 |
| success_uk | varchar(80) | NO | UNI |  | 应用层防重键（成功=唯一值/失败=F+随机串；同码成功态仅一条） |
| create_time | datetime | YES |  |  | 创建时间 |

### `qrcode_add_intent` 加微意图（V29）

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 企业 ID |
| code_id | bigint(20) | NO | MUL |  | 溯源码 ID |
| claim_salesperson_id | bigint(20) | YES |  |  | 本次加微意图对应的领奖员工 ID（V35） |
| unique_value | varchar(64) | NO |  |  | 系统溯源码 |
| state_hash | char(64) | NO | UNI |  | 随机 state 的 SHA-256，回调时校验 |
| status | varchar(16) | NO | MUL | CREATED | CREATED/ADDED/EXPIRED |
| config_id | varchar(64) | YES |  |  | 企微「联系我」渠道配置 ID |
| qr_url | varchar(500) | YES |  |  | 联系我二维码 URL |
| external_userid | varchar(64) | YES |  |  | 回调获得的企微外部联系人 ID |
| expire_time | datetime | NO |  |  | state/意图过期时间 |
| added_time | datetime | YES |  |  | 加微回调时间 |
| create_time | datetime | YES |  |  | 创建时间 |

### `qrcode_payment_order` 红包发放单（V29）

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 发放单 ID |
| tenant_id | varchar(20) | NO | MUL |  | 企业 ID |
| code_id | bigint(20) | NO | MUL |  | 溯源码 ID |
| unique_value | varchar(64) | NO |  |  | 系统溯源码 |
| activity_id | bigint(20) | NO | MUL |  | 活动 ID |
| bind_id | bigint(20) | NO |  |  | 企微绑定 ID |
| user_hash | char(64) | NO | MUL |  | external_userid 稳定哈希，用于顾客身份和支付查询；不按人限领 |
| mch_billno | varchar(32) | YES | UNI |  | 原商户单号；发放/查询始终使用此单，不得换单重付 |
| amount_fen | int(11) | NO |  |  | 发放金额（分） |
| prize_id | bigint(20) | YES | MUL |  | 奖项 ID 快照（V32） |
| prize_name | varchar(64) | YES |  |  | 奖项名称快照（V32） |
| channel | varchar(20) | NO |  | wework_redpack | 通道（wework_redpack/wx_transfer/mock；V34） |
| mch_id | varchar(32) | YES |  |  | 支付单固化商户号（V34） |
| appid | varchar(64) | YES |  |  | 支付单固化收款 openid AppID（V34） |
| transfer_mode | varchar(20) | YES |  |  | confirm/auto，支付单固化（V34） |
| channel_status | varchar(40) | YES |  |  | 微信原始转账/授权状态（V34） |
| package_info | varchar(1024) | YES |  |  | 逐笔确认 package，仅对当前顾客返回；后台只显示是否已生成（V34） |
| customer_id | bigint(20) | YES | MUL |  | 领取顾客身份 ID（V33/V34） |
| authorization_id | varchar(128) | YES |  |  | 免确认授权关联标识；首次发送时暂存商户授权单号，成功后可存微信授权 ID（V34） |
| status | varchar(16) | NO | MUL |  | PROCESSING/UNKNOWN/SUCCESS/FAILED |
| channel_order_no | varchar(128) | YES |  |  | 企业微信/微信支付通道单号 |
| fail_code | varchar(64) | YES |  |  | 明确失败码或 UNKNOWN 原因码 |
| fail_reason | varchar(500) | YES |  |  | 失败/未知原因 |
| query_count | int(11) | NO |  | 0 | 已查询次数 |
| last_query_time | datetime | YES |  |  | 最近查询时间 |
| next_query_time | datetime | YES | MUL |  | 下次退避查询时间 |
| request_time | datetime | YES |  |  | 首次发送时间；存在后重试只查询 |
| success_time | datetime | YES |  |  | 成功时间 |
| create_time/update_time | datetime | YES |  |  | 创建/更新时间 |

`PROCESSING/UNKNOWN` 均占用活动预算并锁定码；只有明确 `FAILED` 才释放，`SUCCESS` 后码状态变为已领奖。

### `qrcode_secret` 活码企业密钥

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | UNI |  | 租户id（行属主企业） |
| secret_enc | varchar(255) | NO |  |  | HMAC密钥（AES加密存储） |
| version | int(11) | NO |  | 1 | 版本（轮换+1） |
| status | varchar(1) | NO |  | 0 | 状态（0正常） |
| create_time | datetime | YES |  |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |

### `sale_order_qrcode` 销售单-活码关联

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO |  |  | 租户id（行属主企业） |
| order_id | bigint(20) | NO | MUL |  | 销售单id |
| item_id | bigint(20) | NO | MUL |  | 销售明细id |
| code_id | bigint(20) | NO | MUL |  | 唯一码id |
| unique_value | varchar(64) | NO |  |  | 唯一值（冗余便于排查） |
| create_time | datetime | YES |  |  | 创建时间 |

### `qrcode_wework_bind` 活码企微绑定

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | MUL |  | 租户id（行属主企业） |
| intent_id | bigint(20) | YES | UNI |  | 关联的加微意图 ID（V29） |
| code_id | bigint(20) | NO | MUL |  | 唯一码id |
| unique_value | varchar(64) | NO |  |  | 唯一值（冗余便于排查） |
| external_userid | varchar(64) | NO | MUL |  | 企微外部联系人id |
| external_userid_hash | char(64) | YES | MUL |  | external_userid 的 SHA-256，用于稳定顾客识别/查询（V29；V33 补索引） |
| openid_enc | varchar(500) | YES |  |  | convert_to_openid 得到的微信 openid，AES 加密（V29） |
| openid_error | varchar(200) | YES |  |  | openid 转换失败原因（V29） |
| create_time | datetime | YES |  |  | 创建时间 |

### V33 顾客、上报快照与退货审计增量

V33 适用于已执行到 V32 的存量库；执行前必须运行 `deploy/qrcode-v33-preflight.sql`，已存在的列/索引不得重复执行。

**新表 `qrcode_wework_customer`**：`id`、`tenant_id`、`external_userid`、`external_userid_hash`、`openid_enc`、`openid_error`、`nickname`、`remark`、`contact_userid`、`relation_status`、`first_bind_time`、`last_seen_time`、`create_time`、`update_time`；唯一键 `(tenant_id, external_userid_hash)`，普通索引 `(tenant_id, external_userid)`。完整 external_userid/openid 不得出现在普通列表、导出或顾客 H5。

**`qrcode_wework_bind` 新增**：`customer_id`、`bind_source`、`verified`、`contact_userid`、`last_seen_time`，以及索引 `(tenant_id, code_id, external_userid_hash)`。历史绑定按租户和 hash 归并到顾客。

**`qrcode_scan_log` 新增**：`customer_id`（已识别顾客；匿名扫码为空）。

**`qrcode_claim_log` 新增**：`bind_id`、`customer_id`、`external_userid_hash`，以及 `(tenant_id, external_userid_hash)`、`bind_id` 索引。`external_userid` 列继续只保存脱敏值。

**`qrcode_unique_code` 新增**：`report_merchant_id`、`report_store_id`、`report_operator_type`、`report_operator_id`、`report_operator_name`、`return_flag`、`return_time`、`return_order_no`。状态 `0/1/2` 不变；派生展示状态另见 `WAIT_REPORT/RETURNED/WAIT_CLAIM/CLAIMING/CLAIMED/CLAIMED_RETURNED`，不新增数据库状态枚举。

**菜单与配置**：新增按钮权限 `901303 / fawrs:qrcode:identity`，加入企业套餐并只自动授予租户 `admin` 角色；平台配置新增 `qrcode.claim.min_amount_fen=100` 和 `qrcode.claim.ticket_hours=24`。`qrcode_activity.per_user_limit` 保留历史列但不再参与业务校验，V33 将现有值置为 `0`。

### V34 新版商家转账、授权与回调事件增量

V34 适用于已执行 V33 的库；执行前必须运行 `deploy/qrcode-v34-preflight.sql`，已有列/索引跳过对应 ALTER，不得重复执行。

**`tenant_wework_config` 新增**：`transfer_mode`、`transfer_appid`、`transfer_scene_id`、`transfer_scene_report`、`merchant_private_key_enc`、`merchant_cert_serial`、`wechatpay_public_key_id`、`wechatpay_public_key_enc`、`transfer_single_max_fen`；`provider` 扩展为 `mock/wework/wx_transfer`。私钥、公钥和 APIv3 密钥均 AES 加密保存，Admin 只返回 `hasMerchantPrivateKey/hasWechatpayPublicKey` 等布尔状态。

**`qrcode_payment_order` 新增**：上述支付单固化字段及 `(tenant_id, channel_status, next_query_time)` 索引。`PROCESSING/UNKNOWN` 不释放码锁、奖项和预算；只有明确 `FAILED` 释放，`SUCCESS` 转为已领奖。

**新表 `qrcode_transfer_auth`**：`id`、`tenant_id`、`customer_id`、`external_userid_hash`、`mch_id`、`appid`、`scene_id`、`out_authorization_no`、`authorization_id`、`channel_status`、`request_time`、`success_time`、`expire_time`、`create_time`、`update_time`；`out_authorization_no` 全局唯一，有效授权查询索引为 `(tenant_id, mch_id, appid, external_userid_hash, scene_id, channel_status)`。

**新表 `qrcode_payment_event`**：`id`、`tenant_id`、`event_id`、`event_type`、`mch_bill_no`、`channel_status`、`process_status`、`create_time`、`update_time`；唯一键 `(tenant_id, event_id)`，`process_status=RECEIVED/PROCESSED`。回调原始密文和密钥不写入业务日志。

### V35 领奖归属、当前员工企微校验与 UnionID 留存

V35 适用于已执行 V34 的库；执行前必须运行 `deploy/qrcode-v35-preflight.sql`。已有列、索引或菜单表示可能已部分执行，应逐条跳过已成功对象，不得重复 `ADD COLUMN/ADD KEY`。

**归属规则**：店员本人上报固定归属本人；店长账号依次使用本次显式选择、`store.account_salesperson_id`、空；商家代报必须选择门店并显式选择员工。领奖归属与销售业绩店员相互独立。历史数据只回填能由 `report_operator_type='staff'`、操作人、门店和租户共同确认的记录，来源为 `BACKFILL`；商家/店长及无法可靠匹配的数据不猜测回填。

**`qrcode_wework_customer` 新增**：`unionid_enc`（AES 加密）、`unionid_hash`、`unionid_appid`、`unionid_fetch_time`，以及 `(tenant_id, unionid_hash)` 索引。UnionID 只用于后续同开放平台主体的商城映射，V35 不执行商城关系检查或写入。

**`tenant_wework_config` 新增**：`open_platform_appid`，用于标记顾客 UnionID 所属开放平台应用；不保存开放平台 secret。

**新表 `qrcode_claim_owner_log`**：`id`、`tenant_id`、`code_id`、`report_order_no`、`old_salesperson_id`、`new_salesperson_id`、`owner_source`、`change_reason`、`operator_id`、`operator_name`、`trace_no`、`create_time`；索引为 `(tenant_id, code_id, id)`、`(tenant_id, report_order_no, id)`、`(trace_no)`。一次批量改派共用一个 `trace_no`，逐码记录前后归属。

**改派边界**：仅已上报门店的码可按整批处理；任一码不存在、跨企业、已领奖、存在支付处理中锁或任何支付单时整批回滚。普通门店新增/编辑接口不接受 `accountSalespersonId`，该字段只能通过 `/fawrs/org/store/claim-owner/{storeId}/{id}` 维护。新按钮权限 `901304 / fawrs:qrcode:claimOwner:edit` 加入企业套餐，并只自动授予已有活码菜单的租户 `admin` 角色。

### `tenant_wework_config` 租户级微信凭证

| 字段 | 类型 | 可空 | 键 | 默认 | 说明 |
|---|---|---|---|---|---|
| id | bigint(20) | NO | PRI |  | 主键 |
| tenant_id | varchar(20) | NO | UNI |  | 租户id（行属主企业） |
| provider | varchar(20) | NO |  | mock | 发放通道（mock/wework/wx_transfer，V34） |
| corp_id | varchar(64) | YES |  |  | 企业微信 corpid |
| corp_secret_enc | varchar(500) | YES |  |  | 企微应用 secret（AES 加密存储） |
| mch_id | varchar(32) | YES |  |  | 企业支付商户号（企微绑定的微信支付商户号） |
| api_v3_key_enc | varchar(500) | YES |  |  | 微信支付 APIv3 密钥（AES 加密存储） |
| api_v2_key_enc | varchar(500) | YES |  |  | 微信支付 APIv2 密钥，企微红包签名使用（AES，V29） |
| pay_cert_enc | mediumblob | YES |  |  | 商户 PKCS12 证书，整体 AES 加密入库（V29） |
| pay_cert_password_enc | varchar(500) | YES |  |  | 商户 PKCS12 证书密码（AES，V29） |
| contact_config_id | varchar(64) | YES |  |  | 企微「联系我」活码 config_id |
| contact_qr_url | varchar(255) | YES |  |  | 「联系我」二维码图片URL（落地页展示） |
| contact_userids | varchar(500) | YES |  |  | 临时「联系我」接待成员 userid，逗号分隔（V29） |
| agent_id | varchar(32) | YES |  |  | 企微自建应用 agentid（OAuth 网页授权必需，M11-11.8 V19） |
| pay_agent_id | varchar(64) | YES |  |  | 企微支付应用 agentid，参与红包签名/配置校验（V29） |
| pay_secret_enc | varchar(500) | YES |  |  | 企微支付应用 secret，用于 `workwx_sign`（AES，V29） |
| callback_token | varchar(64) | YES |  |  | 企微回调 Token（URL 验证/事件验签，M11-11.8 V19） |
| callback_aes_key_enc | varchar(500) | YES |  |  | 企微回调 EncodingAESKey（AES 加密存储，43 位，M11-11.8 V19） |
| remark | varchar(500) | YES |  |  | 备注 |
| create_time | datetime | YES |  |  | 创建时间 |
| update_time | datetime | YES |  |  | 更新时间 |
