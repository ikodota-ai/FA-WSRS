# 用友（Yonyou）ERP 接口映射表

> 博翔零售快速报销售系统（FA-WSRS）· 博翔软件
> 版本：v1.0（2026-10-03）　适用：用友 YonSuite/畅捷通开放接口对接
> ⚠️ 与 GJP 同样约定：用友真实开放平台（YonSuite/畅捷通）报文基线以拿到厂商沙箱账号实测为准；
> 本契约按其已知风格（appId/appSecret 换 access_token 的类 OAuth client_credentials + JSON 报文 + camelCase 字段 + code "00000" 成功）预定义，差异只落适配器层与本文档。

## 1. 适配器与认证

| 项 | 约定 |
|---|---|
| 租户配置 erp_type | `yonyou` |
| 认证模式 | **两阶段令牌**：① `POST {baseUrl}/yonyou/open/auth/token` 用 appId/appSecret 换 access_token（expiresIn 秒）→ ② 业务请求头 `access_token`；客户端缓存令牌（提前 60s 视为过期），收到 `40103` 自动重取并重试一次 |
| 提交方式 | JSON body（数字字段为 JSON 数字；明细 `details` 数组） |
| 通用响应 | `{code, message, data}`；`code="00000"` 成功，其余失败附 message |
| 限流/超时 | 无分页；42900 进补偿退避；连接 3s / 读 5s |

## 2. 三接口字段映射

### ① 商品资料查询 `POST /yonyou/open/api/product/get`

| FA-WSRS 契约 | 用友报文 | 说明 |
|---|---|---|
| barcode（请求） | `barcode` | |
| ErpProduct.barcode | `data.barcode` | |
| ErpProduct.productCode | `data.code` | 存货编码 |
| ErpProduct.productName | `data.name` | |
| ErpProduct.colorName | `data.color` | 待真实账号确认 |
| ErpProduct.sizeName | `data.size` | 同上 |
| ErpProduct.retailPrice | `data.retailPrice` | JSON 数字 |
| ErpProduct.imageUrl | `data.imageUrl` | 可空 |
| 未建档 → null | `code="40404"` | 转 OCR 建档，不抛异常 |

### ② 销售单提交 `POST /yonyou/open/api/saleorder/create`

| FA-WSRS 契约 | 用友报文 | 说明 |
|---|---|---|
| orderNo | `billNo` | 幂等键 |
| storeCode | `storeCode` | |
| bizDate | `bizDate`（yyyy-MM-dd） | |
| totalQty / totalAmount | `totalQty` / `totalAmount` | JSON 数字 |
| items[] | `details[]`：`barcode`/`qty`/`price`/`amount` | |
| 返回 erp_order_no | `data.erpBillNo` | 回写 erp_sync_log.erp_doc_no |

### ③ 退货单提交 `POST /yonyou/open/api/returnorder/create`

| FA-WSRS 契约 | 用友报文 | 说明 |
|---|---|---|
| returnNo | `billNo` | 幂等键 |
| sourceOrderNo | `sourceBillNo` | |
| type / reason | `returnType` / `reason` | |
| items[] | `details[]`（同销售单） | |
| 返回 erp_return_no | `data.erpBillNo` | |

## 3. 错误码映射

| code | 含义 | ErpClient 侧行为 |
|---|---|---|
| `00000` | 成功 | 正常返回 |
| `40000` | 参数错误 | 抛 ErpException |
| `40100` | 凭证错误（token 换取失败） | 抛 ErpException |
| `40103` | access_token 无效/过期 | **自动重取令牌重试一次**，仍失败抛 ErpException |
| `40404` | 商品未建档（仅商品查询） | 返回 null |
| `42900` | 限流（阈值待真实账号确认） | 抛 ErpException（补偿重试） |
| `50000` | 服务端错误 | 抛 ErpException（补偿重试） |

## 4. 联调底座与待确认清单

- demo-erp 以 `--spring.profiles.active=yonyou` 启动即用友报文形态；内置凭证 `yonyou-demo`/`yonyou-secret-dev-only`；管理口 `POST /demo-erp/admin/revoke-auth?type=yonyou` 吊销全部令牌（演练自动重取）。
- 待真实账号确认：① 真实产品系（YonSuite vs 畅捷通 T+）与报文基线；② token 端点路径与有效期；③ 颜色/尺码字段名；④ 错误码全集与限流阈值；⑤ 门店/组织映射方式。
