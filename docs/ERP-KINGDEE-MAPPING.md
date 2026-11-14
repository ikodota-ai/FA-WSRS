# 金蝶（Kingdee）ERP 接口映射表

> 博翔零售快速报销售系统（FA-WSRS）· 博翔软件
> 版本：v1.0（2026-10-03）　适用：金蝶云星空（K3Cloud）/精斗云开放接口对接
> ⚠️ K3Cloud 真实 WebAPI 为 acctID/username/password 会话 + 服务桩（*.common.kdsvc）形态；
> 本契约按其已知风格（登录拿会话 + `kdservice-sessionid` 请求头 + 嵌套 Result/ResponseStatus 包络 + F 前缀字段/FEntity 明细）预定义，待真实账号确认，差异只落适配器层与本文档。

## 1. 适配器与认证

| 项 | 约定 |
|---|---|
| 租户配置 erp_type | `kingdee` |
| 认证模式 | **会话登录**：① `POST {baseUrl}/kingdee/api/auth/login` 用 appId/appSecret 换 sessionId（expiresIn 秒）→ ② 业务请求头 `kdservice-sessionid`；客户端缓存会话（提前 60s 视为过期），收到错误码 `40100` 自动重登录并重试一次 |
| 提交方式 | JSON body（数字字段为 JSON 数字；明细 `FEntity` 数组，K3Cloud 习惯） |
| 通用响应 | `{Result:{ResponseStatus:{IsSuccess,Errors:[{ErrorCode,Message}]}, Result:{...}}}`；IsSuccess=true 成功 |
| 限流/超时 | 无分页；42901 进补偿退避；连接 3s / 读 5s |

## 2. 三接口字段映射

### ① 商品资料查询 `POST /kingdee/api/product/query`

| FA-WSRS 契约 | 金蝶报文 | 说明 |
|---|---|---|
| barcode（请求） | `FBarcode` | |
| ErpProduct.barcode | `Result.FBarcode` | |
| ErpProduct.productCode | `Result.FNumber` | K3Cloud 物料编号习惯 |
| ErpProduct.productName | `Result.FName` | |
| ErpProduct.colorName | `Result.FColor` | 待真实账号确认 |
| ErpProduct.sizeName | `Result.FSize` | 同上 |
| ErpProduct.retailPrice | `Result.FRetailPrice` | JSON 数字 |
| ErpProduct.imageUrl | `Result.FImageUrl` | 可空 |
| 未建档 → null | IsSuccess=false 且 `Errors[0].ErrorCode="40401"` | 转 OCR 建档 |

### ② 销售单提交 `POST /kingdee/api/saleorder/push`

| FA-WSRS 契约 | 金蝶报文 | 说明 |
|---|---|---|
| orderNo | `FBillNo` | 幂等键 |
| storeCode | `FStoreCode` | 对应 K3Cloud 仓库/门店（实施映射） |
| bizDate | `FDate`（yyyy-MM-dd） | |
| totalQty / totalAmount | `FTotalQty` / `FTotalAmount` | JSON 数字 |
| items[] | `FEntity[]`：`FBarcode`/`FQty`/`FPrice`/`FAmount` | K3Cloud 单据体习惯 |
| 返回 erp_order_no | `Result.FErpBillNo` | |

### ③ 退货单提交 `POST /kingdee/api/returnorder/push`

| FA-WSRS 契约 | 金蝶报文 | 说明 |
|---|---|---|
| returnNo | `FBillNo` | 幂等键 |
| sourceOrderNo | `FSourceBillNo` | |
| type / reason | `FReturnType` / `FReason` | |
| items[] | `FEntity[]`（同销售单） | |
| 返回 erp_return_no | `Result.FErpBillNo` | |

## 3. 错误码映射

| ErrorCode | 含义 | ErpClient 侧行为 |
|---|---|---|
| （IsSuccess=true） | 成功 | 正常返回 |
| `40001` | 参数错误 | 抛 ErpException |
| `40101` | 凭证错误（登录失败） | 抛 ErpException |
| `40100` | 会话无效/过期 | **自动重登录重试一次**，仍失败抛 ErpException |
| `40401` | 商品未建档（仅商品查询） | 返回 null |
| `42901` | 限流（阈值待真实账号确认） | 抛 ErpException（补偿重试） |
| `50001` | 服务端错误 | 抛 ErpException（补偿重试） |

## 4. 联调底座与待确认清单

- demo-erp 以 `--spring.profiles.active=kingdee` 启动即金蝶报文形态；内置凭证 `kingdee-demo`/`kingdee-secret-dev-only`；管理口 `POST /demo-erp/admin/revoke-auth?type=kingdee` 吊销全部会话（演练自动重登录）。
- 待真实账号确认：① 真实产品系（K3Cloud vs 精斗云）与登录方式（acctID/username/password vs appId/appSecret）；② 服务桩路径形态（*.common.kdsvc）；③ 颜色/尺码对应辅助属性字段；④ 错误码全集与限流阈值；⑤ 门店/仓库映射方式。
