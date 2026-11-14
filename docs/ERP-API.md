# ERP 对接标准接口文档

> 博翔零售快速报销售系统（FA-WSRS）· 博翔软件
> 版本：v1.0（2026-10-02）　适用：ERP 厂商对接方 / 实施 / 测试
> 本文档随系统交付；Demo ERP 模拟服务端为本协议的参考实现。

## 1. 概述

系统与 ERP 之间通过 **HTTPS/HTTP + form 表单 + HMAC-SHA256 签名** 交互，共 3 个接口：

| # | 接口 | 方向 | 路径 |
|---|---|---|---|
| ① | 商品资料查询 | 系统 → ERP | `POST {baseUrl}/erp/product/query` |
| ② | 销售单提交 | 系统 → ERP | `POST {baseUrl}/erp/sale/push` |
| ③ | 退货单提交 | 系统 → ERP | `POST {baseUrl}/erp/return/push` |

对接流程：平台/批发商申请凭证（AppKey/AppSecret）→ 按本文档实现三接口 → 批发商后台「ERP 对接」页配置 → 测试商品查询 → 启用。

## 2. 签名约定（必看）

### 2.1 请求头

| 请求头 | 说明 |
|---|---|
| `X-App-Key` | 分配的 AppKey |
| `X-Timestamp` | 秒级 Unix 时间戳，与服务器误差 >300s 拒绝 |
| `X-Nonce` | 随机串（建议 UUID 去横线），防重放 |
| `X-Sign` | 签名，**大写十六进制** |

### 2.2 算法

```
1. 收集全部业务参数（form 表单字段）+ timestamp + nonce
2. 按参数名 key 升序排序
3. 拼接为 k=v&k=v 形式（值为空按空串）
4. X-Sign = UPPERCASE( HMAC_SHA256(拼接串, AppSecret) 的 hex )
```

### 2.3 固定样例（互验用）

- 业务参数：`barcode=ERP000000001`，`timestamp=1700000000`，`nonce=abc123`
- AppSecret：`demo-secret-dev-only`
- 拼接串：`barcode=ERP000000001&nonce=abc123&timestamp=1700000000`
- **期望签名：`8160946E216F4402FC228798B9325ECB2E41B7787136B2282087AA7F8239E10E`**

Python 参考：

```python
import hmac, hashlib
params = {'barcode': 'ERP000000001', 'timestamp': '1700000000', 'nonce': 'abc123'}
s = '&'.join(f'{k}={params[k]}' for k in sorted(params))
sign = hmac.new(b'demo-secret-dev-only', s.encode(), hashlib.sha256).hexdigest().upper()
assert sign == '8160946E216F4402FC228798B9325ECB2E41B7787136B2282087AA7F8239E10E'
```

## 3. 通用响应

```json
{ "code": 0, "msg": "ok", "data": { } }
```

- `code=0` 成功；非 0 失败并附 `msg`。
- 验签失败统一返回：`40100` 缺少签名头 / `40101` AppKey 不存在 / `40102` 签名校验失败或时间戳超容差。

## 4. 接口明细

### ① 商品资料查询 `POST /erp/product/query`

| 参数 | 必填 | 说明 |
|---|---|---|
| barcode | 是 | 商品条码 |

成功响应 `data`：

```json
{
  "barcode": "ERP000000001",
  "product_code": "ERP1001",
  "product_name": "ERP-Demo运动鞋",
  "color_name": "白色",
  "size_name": "40",
  "retail_price": 259.00,
  "image_url": ""
}
```

商品不存在返回 `code=40401`（系统将回退到 OCR 字段建档）。

### ② 销售单提交 `POST /erp/sale/push`

| 参数 | 必填 | 说明 |
|---|---|---|
| order_no | 是 | 销售单号（幂等键，重复推送须返回原 ERP 单号） |
| store_code | 是 | 门店编码 |
| biz_date | 是 | 业务日期 `yyyy-MM-dd` |
| total_qty | 是 | 总件数 |
| total_amount | 是 | 总金额（元，两位小数） |
| items | 是 | 明细 JSON 串：`[{"barcode":"...","qty":2,"unit_price":259.00,"amount":518.00}]` |

成功响应 `data`：`{"erp_order_no": "DEMO-ERP-SO..."}`，系统回写留存。

### ③ 退货单提交 `POST /erp/return/push`

| 参数 | 必填 | 说明 |
|---|---|---|
| return_no | 是 | 退货单号（幂等键） |
| source_order_no | 是 | 原销售单号 |
| type | 是 | `partial` 部分退 / `void` 整单作废 |
| reason | 否 | 退货原因 |
| items | 是 | 明细 JSON 串（同销售单） |

成功响应 `data`：`{"erp_return_no": "DEMO-ERP-R-SR..."}`。

## 5. Demo ERP 联调

开发期可使用随系统交付的 Demo ERP 模拟服务端（`demo-erp`，默认端口 8090）：

- 内置凭证：`fawrs-demo` / `demo-secret-dev-only`（另可管理口动态登记）
- 内置商品库：`ERP000000001`（运动鞋 ¥259）/ `ERP000000002`（卫衣 ¥329）/ `ERP000000003`（休闲裤 ¥199）
- 管理口（联调辅助，非对接接口）：
  - `POST /demo-erp/admin/fault?type=sale|return|product&count=N` 故障注入（接下来 N 次强制失败）
  - `GET /demo-erp/admin/state` 已接收单据核查
  - `GET /demo-erp/admin/products` 商品库
  - `POST /demo-erp/admin/credential` 登记凭证
  - `POST /demo-erp/admin/reset` 清空

## 6. 异常与可用性约定

- 推送为**异步**执行：ERP 故障不影响门店报销售；系统留痕（erp_sync_log）并自动补偿重推（最多 5 次），后台可手动重推。
- ERP 侧须保证**幂等**：同一 order_no / return_no 重复提交返回原 ERP 单号。
- 超时约定：连接 3s、读取 5s，超时按失败进入补偿。

## 7. 附录：管家婆（GJP）接入备忘

> M8 交付：管家婆适配器（erp_type=`gjp`）。字段级映射、错误码与待确认清单详见《ERP-GJP-MAPPING.md》，本节为接入速查。

### 7.1 与标准协议的差异

| 项 | 标准协议（http） | 管家婆（gjp） |
|---|---|---|
| 提交方式 | form 表单 | JSON body（标量字段一律 JSON 字符串；明细为 `FItems` 数组） |
| 签名 | HMAC-SHA256 大写 hex | MD5 大写 hex：`MD5(appSecret + 标量参数排序拼接(k1v1k2v2…无分隔) + appSecret)` |
| 认证头 | `X-App-Key`/`X-Timestamp`/`X-Nonce`/`X-Sign` | `appkey`/`timestamp`/`nonce`/`sign` |
| 响应 | `{code:0,msg,data}` | `{success,errorCode,errorDesc,result}` |
| 未建档 | `code=40401` | `success=false, errorCode=GJP-404`（系统侧同样转 OCR 建档） |

### 7.2 接口路径与关键字段

| 接口 | 路径 | 关键字段 |
|---|---|---|
| 商品查询 | `POST {baseUrl}/gjp/api/product/get` | 请求 `FBarcode`；响应 `result.FNumber`(款号)/`FName`/`FColor`/`FSize`/`FRetailPrice` |
| 销售单 | `POST {baseUrl}/gjp/api/saleorder/create` | `FBillNo`(幂等键)/`FStoreCode`/`FDate`/`FTotalQty`/`FTotalAmount`/`FItems[]`；返回 `result.FErpBillNo` |
| 退货单 | `POST {baseUrl}/gjp/api/returnorder/create` | `FBillNo`/`FSourceBillNo`/`FReturnType`/`FReason`/`FItems[]`；返回 `result.FErpBillNo` |

### 7.3 联调与切换

1. **契约底座**：demo-erp 以 `--spring.profiles.active=gjp` 启动即为管家婆报文形态（内置凭证 `gjp-demo` / `gjp-secret-dev-only`，管理口与 demo 形态共用）。
2. **租户配置**：批发商后台「ERP 对接」适配器类型选「管家婆」→ 填服务地址/AppKey/AppSecret → 测试商品查询 → 启用。
3. **真实切换**：拿到管家婆真实账号后，按《ERP-GJP-MAPPING.md》§6 待确认清单核对（报文基线/颜色尺码字段名/签名细节/错误码全集），差异只落在适配器层（`GjpErpClient`/`GjpSignUtil`）与本文档，门面与业务零改动。

## 8. 附录：用友（Yonyou）接入备忘

> M8-8.4 交付：用友适配器（erp_type=`yonyou`）。字段级映射与待确认清单详见《ERP-YONYOU-MAPPING.md》。

| 项 | 约定 |
|---|---|
| 认证 | 类 OAuth client_credentials：`POST {baseUrl}/yonyou/open/auth/token`（appId/appSecret）→ access_token；业务请求头 `access_token`；`40103` 自动重取重试 |
| 响应 | `{code,message,data}`，`code="00000"` 成功；未建档 `40404`（转 OCR 建档） |
| 商品查询 | `POST /yonyou/open/api/product/get`：`barcode` → `data.code/name/color/size/retailPrice` |
| 销售单 | `POST /yonyou/open/api/saleorder/create`：`billNo`(幂等)/`storeCode`/`bizDate`/`totalQty`/`totalAmount`/`details[{barcode,qty,price,amount}]` → `data.erpBillNo` |
| 退货单 | `POST /yonyou/open/api/returnorder/create`：`billNo`/`sourceBillNo`/`returnType`/`reason`/`details[]` → `data.erpBillNo` |
| 联调底座 | demo-erp `--spring.profiles.active=yonyou`；凭证 `yonyou-demo`/`yonyou-secret-dev-only`；`POST /demo-erp/admin/revoke-auth?type=yonyou` 吊销令牌演练自动重取 |

## 9. 附录：金蝶（Kingdee）接入备忘

> M8-8.4 交付：金蝶适配器（erp_type=`kingdee`）。字段级映射与待确认清单详见《ERP-KINGDEE-MAPPING.md》。

| 项 | 约定 |
|---|---|
| 认证 | 类 K3Cloud 会话：`POST {baseUrl}/kingdee/api/auth/login`（appId/appSecret）→ sessionId；业务请求头 `kdservice-sessionid`；`40100` 自动重登录重试 |
| 响应 | 嵌套 `{Result:{ResponseStatus:{IsSuccess,Errors:[{ErrorCode,Message}]}, Result}}`；未建档 `Errors[0].ErrorCode="40401"`（转 OCR 建档） |
| 商品查询 | `POST /kingdee/api/product/query`：`FBarcode` → `Result.FNumber/FName/FColor/FSize/FRetailPrice` |
| 销售单 | `POST /kingdee/api/saleorder/push`：`FBillNo`(幂等)/`FStoreCode`/`FDate`/`FTotalQty`/`FTotalAmount`/`FEntity[{FBarcode,FQty,FPrice,FAmount}]` → `Result.FErpBillNo` |
| 退货单 | `POST /kingdee/api/returnorder/push`：`FBillNo`/`FSourceBillNo`/`FReturnType`/`FReason`/`FEntity[]` → `Result.FErpBillNo` |
| 联调底座 | demo-erp `--spring.profiles.active=kingdee`；凭证 `kingdee-demo`/`kingdee-secret-dev-only`；`POST /demo-erp/admin/revoke-auth?type=kingdee` 吊销会话演练自动重登录 |
