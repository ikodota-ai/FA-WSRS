# ERP 对接标准接口文档 · 博翔零售快速报销售系统

> 博翔软件 · 2026
> 本文档描述「博翔零售」与各 ERP 系统之间的对接接口。ERP 方按此文档实现接收端即可完成对接。

## 1. 对接方式
- 协议：HTTP(S) + JSON（UTF-8）
- 方法：POST
- 鉴权：**HMAC-SHA256 签名**，通过请求头传递：
  - `X-App-Key`：应用标识（平台分配的 app_key）
  - `X-Timestamp`：秒级时间戳（误差超过 300 秒拒绝）
  - `X-Nonce`：随机串（用于防重放，可忽略但建议校验）
  - `X-Sign`：签名（大写十六进制）

## 2. 签名算法
```
1. 取「业务参数 + timestamp + nonce」合并为一个参数集合
2. 按参数名（key）升序排序
3. 拼接为 key=value&key=value 形式（去掉末尾 &）
4. sign = UPPERCASE( HMAC_SHA256( 拼接串, app_secret ) )
```

## 3. 接口一：商品资料查询（我方发起）
- 目的：按条码查询货品资料（含图片），用于 OCR 报销售/商品建档。
- 路径：配置项 `product_path`（默认 `/api/product/query`）

请求体：
```json
{ "barcode": "10010101" }
```
响应（成功，`code=0`）：
```json
{
  "code": 0,
  "data": {
    "code": "T1001",
    "name": "圆领T恤",
    "color": "红色",
    "size": "S",
    "retail_price": 199.00,
    "barcode": "10010101",
    "image": "https://img.xxx.com/a.jpg"
  }
}
```

## 4. 接口二：销售单提交（我方推送）
- 目的：门店报销售后，自动把销售单推给 ERP。
- 路径：配置项 `sale_path`（默认 `/api/sale/order`）

请求体：
```json
{
  "order_no": "SO202609011500001234",
  "store_code": "HZ0001",
  "biz_date": "2026-09-01",
  "total_qty": 3,
  "total_amount": 697.00,
  "items": [
    { "barcode": "10010101", "qty": 2, "unit_price": 199.00, "amount": 398.00 },
    { "barcode": "20020102", "qty": 1, "unit_price": 299.00, "amount": 299.00 }
  ]
}
```
响应（成功）：`{ "code": 0, "data": { "erp_order_no": "..." } }`

## 5. 接口三：退货单提交（我方推送）
- 目的：门店退货/作废后，自动把退货单推给 ERP。
- 路径：配置项 `return_path`（默认 `/api/sale/return`）

请求体：
```json
{
  "return_no": "RT202609011500009999",
  "source_order_no": "SO202609011500001234",
  "store_code": "HZ0001",
  "type": "partial",
  "reason": "顾客退回",
  "total_qty": 1,
  "total_amount": 199.00,
  "items": [ { "barcode": "10010101", "qty": 1, "amount": 199.00 } ]
}
```
> `type`：`partial`=部分退货，`void`=整单作废。

## 6. 通用响应与错误码
| code | 含义 |
|---|---|
| 0 | 成功 |
| 非 0 | 失败，`msg` 为错误描述 |

## 7. 对接帮助要点
1. 在「批发商后台 → ERP 对接」填写 Base URL、App Key、App Secret、三个路径，并勾选启用。
2. 用「按条码查询商品」按钮联调商品接口。
3. 门店报一单，查看「同步日志」确认销售单推送成功。
4. 失败不会阻塞门店上报，可在后台重推/查看详情。
