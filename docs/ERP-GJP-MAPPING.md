# 管家婆（GJP）ERP 接口映射表

> 博翔零售快速报销售系统（FA-WSRS）· 博翔软件
> 版本：v1.0（2026-10-02）　适用：管家婆辉煌/分销系列 HTTP 开放接口对接
> 本文是 M8-8.1 交付物：三接口 ↔ 管家婆报文字段映射、认证方式、分页与限流约定。
> ⚠️ 管家婆开放平台（open.grasp.com.cn）未公开 API 文档门户，本报文契约按管家婆已知接口风格
> （HTTP POST + appkey/appSecret + MD5 签名 + JSON 报文 + F 前缀字段习惯）自定义；
> 标注「待真实账号确认」的项以拿到厂商沙箱账号后的实测为准，届时只改本文档与适配器层常量。

## 1. 适配器与认证

| 项 | 通用 HTTP JSON（M4 标准协议） | 管家婆 GJP 适配器 |
|---|---|---|
| 租户配置 erp_type | `http` | `gjp` |
| 提交方式 | form 表单 | JSON body（Content-Type: application/json） |
| 签名算法 | HMAC-SHA256（大写 hex） | MD5（大写 hex） |
| 签名串 | 业务参数+timestamp+nonce 排序拼 `k=v&k=v` | 业务参数（含 timestamp）排序拼 `k1v1k2v2…`（无分隔），前后包 appSecret：`MD5(secret + 拼接 + secret)` |
| 认证头 | `X-App-Key`/`X-Timestamp`/`X-Nonce`/`X-Sign` | `appkey`/`timestamp`（秒级）/`nonce`/`sign` |
| 时间戳容差 | 300s | 300s（待真实账号确认） |
| 通用响应 | `{code:0, msg, data}` | `{success:true, errorCode:"", errorDesc:"", result:{}}` |

### 1.1 签名固定样例（互验用）

- 业务参数：`FBarcode=ERP000000001`，`timestamp=1700000000`，`nonce=abc123`
- appSecret：`gjp-secret-dev-only`
- 排序拼接：`FBarcodeERP000000001nonceabc123timestamp1700000000`
- 待签名串：`gjp-secret-dev-onlyFBarcodeERP000000001nonceabc123timestamp1700000000gjp-secret-dev-only`
- **期望 sign（大写 MD5）：`见 GjpSignUtilTest 固定向量`**（代码侧唯一权威，文档不复制散列值防漂移）

## 2. 三接口字段映射

### ① 商品资料查询

| 项 | FA-WSRS 契约（ErpClient） | 管家婆报文 | 说明 |
|---|---|---|---|
| 路径 | `POST /erp/product/query` | `POST {baseUrl}/gjp/api/product/get` | |
| 请求字段 | barcode | `FBarcode` | 商品条码 |
| 响应·条码 | ErpProduct.barcode | `result.FBarcode` | |
| 响应·款号 | ErpProduct.productCode | `result.FNumber` | 管家婆习惯 FNumber=存货编号 |
| 响应·品名 | ErpProduct.productName | `result.FName` | |
| 响应·颜色 | ErpProduct.colorName | `result.FColor` | 自由项/辅助属性（待真实账号确认字段名） |
| 响应·尺码 | ErpProduct.sizeName | `result.FSize` | 同上 |
| 响应·吊牌价 | ErpProduct.retailPrice | `result.FRetailPrice` | 字符串数字 |
| 响应·图 | ErpProduct.imageUrl | `result.FImageUrl` | 可空 |
| 未建档语义 | 返回 null（转 OCR 建档） | `success=false, errorCode=GJP-404` | **对齐 40401 语义：适配器转 null，不抛异常** |

### ② 销售单提交

| 项 | FA-WSRS 契约 | 管家婆报文 | 说明 |
|---|---|---|---|
| 路径 | `POST /erp/sale/push` | `POST {baseUrl}/gjp/api/saleorder/create` | |
| 单号 | ErpSaleOrder.orderNo | `FBillNo` | 幂等键：同 FBillNo 重复推送返回原 ERP 单号 |
| 门店 | storeCode | `FStoreCode` | 对应管家婆仓库/门店档案（实施时建映射） |
| 业务日期 | bizDate | `FDate`（yyyy-MM-dd） | |
| 总数量 | totalQty | `FTotalQty` | |
| 总金额 | totalAmount | `FTotalAmount` | |
| 明细 | items[] | `FItems[]` | 见下 |
| 明细·条码 | item.barcode | `FItems[].FBarcode` | |
| 明细·数量 | item.qty | `FItems[].FQty` | |
| 明细·单价 | item.unitPrice | `FItems[].FPrice` | |
| 明细·金额 | item.amount | `FItems[].FAmount` | |
| 成功返回 | erp_order_no | `result.FErpBillNo` | 回写 erp_sync_log.erp_doc_no |

### ③ 退货单提交

| 项 | FA-WSRS 契约 | 管家婆报文 | 说明 |
|---|---|---|---|
| 路径 | `POST /erp/return/push` | `POST {baseUrl}/gjp/api/returnorder/create` | |
| 退货单号 | returnNo | `FBillNo` | 幂等键同上 |
| 原销售单 | sourceOrderNo | `FSourceBillNo` | |
| 退货类型 | type | `FReturnType` | |
| 原因 | reason | `FReason` | |
| 明细 | items[] | `FItems[]` | 同销售单明细 |
| 成功返回 | erp_return_no | `result.FErpBillNo` | |

## 3. 错误码映射

| 管家婆 errorCode | 含义 | ErpClient 侧行为 |
|---|---|---|
| （空）+ success=true | 成功 | 正常返回 |
| `GJP-400` | 参数错误 | 抛 ErpException（留痕转补偿） |
| `GJP-401` | 签名/凭证错误 | 抛 ErpException |
| `GJP-404` | 商品未建档（仅商品查询） | **返回 null**（转 OCR 建档，不算失败） |
| `GJP-429` | 限流（待真实账号确认阈值） | 抛 ErpException（补偿任务重试） |
| `GJP-500` | 服务端错误 | 抛 ErpException（补偿任务重试） |
| 非 JSON/超时/连接失败 | 网络异常 | 抛 ErpException（补偿任务重试） |

## 4. 分页与限流

| 项 | 约定 | 说明 |
|---|---|---|
| 分页 | 三接口均无分页（单条查询/单张单据推送） | 商品批量同步不在本期范围 |
| 限流 | 客户端侧串行推送 + 失败走 ErpCompensationJob 退避重试 | 厂商 QPS 阈值待真实账号确认；命中 GJP-429 进补偿 |
| 超时 | 连接 3s / 读 5s（与 http 适配器一致） | 管家婆服务多为局域网/专网部署，超时从严 |

## 5. 联调底座与切换

- **契约测试底座**：demo-erp 以 `--spring.profiles.active=gjp` 启动即为管家婆报文形态（第二 profile），与默认 demo 形态互不影响；凭证 `gjp-demo`/`gjp-secret-dev-only`（内置，亦可用 demo-erp 管理口动态登记）。
- **租户切换**：批发商后台「ERP 对接」适配器类型选「管家婆」→ 填 baseUrl/appkey/appSecret → 测试商品查询 → 启用。门面与业务层零改动。
- **沙箱留证**：见 DEV-ENV.md §14 与 PLAN.md M8 进度段。

## 6. 待真实账号确认清单（8.4 滚动）

| # | 待确认项 | 影响面 |
|---|---|---|
| 1 | 管家婆真实产品系（辉煌/分销/云 ERP）与报文基线 | 仅适配器层常量与路径 |
| 2 | 颜色/尺码真实字段名（自由项 vs 辅助属性） | GjpErpClient 字段映射 |
| 3 | 签名算法细节（是否含 body 整体 MD5、时间戳单位） | GjpSignUtil |
| 4 | 错误码全集与限流阈值 | 错误码映射表 |
| 5 | 门店/仓库档案映射方式 | 实施手册 |

## 7. 其他厂商接入状态（8.4 滚动排期）

按「调研 → 适配器 → 模拟端 profile → 契约测试」同模板逐个接，拿到哪个厂商账号先核对哪个：

| 厂商 | erp_type | 状态 | 备注 |
|---|---|---|---|
| 用友（YonSuite/畅捷通） | `yonyou` | **已接入（2026-10-03）** | 契约《ERP-YONYOU-MAPPING.md》：token 两阶段认证；待真实账号核对 |
| 金蝶（K3Cloud/精斗云） | `kingdee` | **已接入（2026-10-03）** | 契约《ERP-KINGDEE-MAPPING.md》：会话登录 + 嵌套 Result 包络；待真实账号核对 |
| 自定义 | `http`（已交付） | 可用 | 走《ERP 对接标准接口文档》 |
