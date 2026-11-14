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
