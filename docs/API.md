# FA-WSRS API 接口文档（终版 v1.0）

> 以后端控制器源码为准并持续补充。约定：后台接口需 `Authorization: Bearer <token>` + `clientid: e5cd7e4891bf95d1d19206ce24a7b32e`；门店端 clientid 固定 `fawrsapp`；免登录接口无需 token。响应统一 `{code,msg,data}`（200 成功 / 401 未登录 / 403 无权限 / 500 业务异常）。ERP 厂商对接协议见 `docs/ERP-API.md`。

## 批发商·通知记录（本租户日志/接收人查看/本租户失败重发）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/fawrs/notify/page` | 后台 | 本租户通知记录分页 |
| GET | `/fawrs/notify/receiver` | 后台 | 本租户接收人查看（平台配置） |
| POST | `/fawrs/notify/resend/{logId}` | 后台 | 本租户失败重发 |

## 门店端认证（登录/登出/当前身份）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/store-api/auth/brand` | 免登录 | 品牌配置下发（免登录；登录页与"我的"页共用）。代发小程序带 tenantId 时下发租户品牌，否则平台默认品牌 |
| GET | `/store-api/auth/info` | 门店端 |  |
| POST | `/store-api/auth/login` | 免登录 |  |
| POST | `/store-api/auth/logout` | 门店端 |  |

## 门店端-销售单据（即扫即报、查单）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/store-api/sale/page` | 门店端 | 分页查单（store/staff 看本店，merchant 看名下） |
| GET | `/store-api/sale/resolve/{barcode}` | 门店端 | 条码解析（扫码页即扫即显：商品/SKU/零售价快照） |
| POST | `/store-api/sale/scan` | 门店端 | 扫溯源码报销售（验签+状态检查+scan_log 留痕，返回 SKU 与 qrcode.traceCode；历史厂家条码继续兼容） |
| POST | `/store-api/sale/return` | 门店端 | 退货/作废（幂等；store/staff 可操作；商家只读不可） |
| POST | `/store-api/sale/submit` | 门店端 | 报销售提交（幂等：同 requestId 返回原单；店员/店长可报本店，商家可传名下 `storeId` 代报） |
| GET | `/store-api/sale/{id}` | 门店端 | 单据详情（含明细与营业员；强制本店/名下范围） |

销售上报明细优先传 `skuId` 与 `traceCodes`；`uniqueValues` 仅作为历史客户端兼容别名。新溯源码必须与明细 SKU 一致，数量按码数计算；历史无 SKU 码仍可按厂家条码匹配。扫码接口返回 `skuId`、`sku` 和 `qrcode.traceCode`，扫码动作本身不改码状态。

V35 起提交体可传 `storeId`、`claimSalespersonId`：店员强制归属本人；店长未显式选择时使用门店 `accountSalespersonId`；商家必须选择名下门店，未显式选择员工时允许归属为空。`salespersonIds` 仅表示业绩店员，与领奖归属独立。

## 活码营销（企业后台，一物一码）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/fawrs/qrcode/activity/page` | 后台 | 活动分页（keyword/status） |
| GET | `/fawrs/qrcode/activity/rule-config` | 后台 | 活动规则配置（`minRedpackFen`，取后端 `fawrs.integration.qrcode.min-redpack-fen`） |
| GET | `/fawrs/qrcode/activity/{id}` | 后台 | 活动详情 |
| POST | `/fawrs/qrcode/activity` | 后台 | 新建活动（`claimEnabled` 默认 true；关闭时 rewardRule 可为空并强制清空） |
| PUT | `/fawrs/qrcode/activity/{id}` | 后台 | 编辑活动（关闭领奖时清空 rewardRule，时间窗可为空） |
| PUT | `/fawrs/qrcode/activity/{id}/status/{status}` | 后台 | 状态机（1启用/2停用/3结束；仅开启领奖时强校验时间窗+规则） |
| DELETE | `/fawrs/qrcode/activity/{id}` | 后台 | 删除（仅草稿且无码） |
| GET | `/fawrs/qrcode/sku/options` | 后台 | 当前企业可发码条码分页（keyword；每个厂家条码一行，含 `barcodeId/barcode/skuId` 及商品资料） |
| GET | `/fawrs/qrcode/batch/page` | 后台 | 批次分页（activityId） |
| POST | `/fawrs/qrcode/batch/generate` | 后台 | 手工单批次发码：`traceEnabled`（默认 true）、`itemEnabled`（默认 false）、`tracePrefix`、`batchName`（空=活动名）、`items[{barcodeId,skuId,quantity,seqLen}]`；一个活动已有批次时拒绝 |
| POST | `/fawrs/qrcode/batch/generate-rows` | 后台 `fawrs:qrcode:edit` | 旧版按条码行发码；同样受“一个活动一个手工批次”限制，新 Admin 改用 `/generate` |
| POST | `/fawrs/qrcode/batch/import` | 后台 | 历史 Excel 导入（列：条码/数量/序号长度/批次号名称；条码必须匹配当前企业已导入 SKU，序号 max+1 续排+超位扩位） |
| GET/POST | `/fawrs/qrcode/batch/{id}/qrcode.zip` | 后台 | 批次 QR PNG 打包下载（内容={claimBaseUrl}?c=溯源码&s=防伪sign；POST 仅兼容旧版 Admin） |
| GET/POST | `/fawrs/qrcode/batch/{id}/export` | 后台 | 码值 Excel 导出（溯源码/单件码/厂家条码/两类序号/批次；POST 仅兼容旧版 Admin） |
| GET | `/fawrs/qrcode/record/code/page` | 后台 | 码记录分页；`codeKind=TRACE`（默认，仅有溯源码）或 `ITEM`（仅有单件码），其余活动/商家/门店/状态筛选复用数据范围 |
| GET | `/fawrs/qrcode/record/code/{id}` | 后台 | 码详情、扫码/上报/领取/支付时间线 |
| POST | `/fawrs/qrcode/record/claim-owner/batch` | 后台 `fawrs:qrcode:claimOwner:edit` | `{codeIds}` 或 `{reportOrderNo}` 二选一，加 `claimSalespersonId/reason`；支付单创建前整批补录/改派并写审计，任一把关失败全部回滚 |
| GET | `/fawrs/qrcode/record/scan/page` | 后台 | 扫码记录分页（正常+异常） |
| GET | `/fawrs/qrcode/record/claim/page` | 后台 | 领取记录分页 |
| GET | `/fawrs/qrcode/record/identity?type=claim\|payment\|bind&recordId=` | 后台 `fawrs:qrcode:identity` | 查看完整企微身份；再次校验租户和商家/门店数据范围，操作日志不保存响应体 |
| GET | `/fawrs/qrcode/record/code/export` | 后台 `fawrs:qrcode:export` | 按 `codeKind` 分别导出，含 `traceCode/itemCode` |
| GET | `/fawrs/qrcode/record/scan/export` | 后台 `fawrs:qrcode:export` | 扫码记录 Excel 导出 |
| GET | `/fawrs/qrcode/record/claim/export` | 后台 `fawrs:qrcode:export` | 领取记录 Excel 导出 |
| GET | `/fawrs/qrcode/payment/page` | 后台 | 红包发放单分页（PROCESSING/UNKNOWN/SUCCESS/FAILED、原商户单号等） |
| GET | `/fawrs/qrcode/payment/{id}` | 后台 | 发放单详情 |
| POST | `/fawrs/qrcode/payment/{id}/sync` | 后台 `fawrs:qrcode:edit` | 主动查询原商户单；不得更换 `mch_billno` 重付 |
| GET | `/fawrs/qrcode/payment/export` | 后台 `fawrs:qrcode:export` | 发放与对账记录导出 |
| GET | `/fawrs/qrcode/print-template/list` | 后台 | 当前企业单列标签模板列表 |
| POST | `/fawrs/qrcode/print-template` | 后台 | 新建标签模板（15~100mm；可传 `designJson`；元素白名单、坐标越界、QR 尺寸/唯一性、字号与对齐由后端校验；默认模板互斥） |
| PUT | `/fawrs/qrcode/print-template/{id}` | 后台 | 编辑本企业标签模板；`designJson` 为空时沿用旧版 QR 左/上布局 |
| DELETE | `/fawrs/qrcode/print-template/{id}` | 后台 | 删除本企业标签模板；删除默认模板后不自动指定新默认值 |
| GET | `/fawrs/qrcode/batch/{batchId}/print.html` | 后台 | 自包含标签打印页（templateId/skuId/seqStart/seqEnd 可选；仅单件按 itemSeqNum 筛选；QR/Code128 以 Base64 内嵌；模板码类型不匹配返回业务错误） |
| GET/POST | `/fawrs/qrcode/batch/{batchId}/label-images.zip` | 后台 | 商品标签 PNG ZIP（参数同打印页；12px/mm；条目名优先溯源码、否则单件码；单次最多 2000 枚） |
| GET | `/fawrs/qrcode/scan-log/page` | 后台 | 兼容旧版扫码记录分页；新页面使用 `/record/scan/page` |

## 租户级微信凭证（企业后台主账号）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/fawrs/wework-config` | 后台 `fawrs:wework:config` | 凭证详情（脱敏：`hasXxx`、`contactReady`、`redpackReady`、`missingRedpackFields`） |
| PUT | `/fawrs/wework-config` | 后台 `fawrs:wework:config` | 保存凭证（upsert；secret 传空保持不变；wework 材料不完整不得发钱） |
| POST | `/fawrs/wework-config/pay-cert` | 后台 `fawrs:wework:config` | 上传 PKCS12 红包证书（multipart file/password；证书加密存数据库） |

## 领奖落地 H5（免登录，微信/企微内置浏览器打开）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/fawrs/qrcode/r?c=&s=` | 免登录 | 顾客落地页（验签+SKU 溯源+状态文案+处理中状态+引导加企微；scene=claim 留痕） |
| GET | `/fawrs/qrcode/wework/mock-add?c=&s=` | 免登录 | 仅显式 Mock 通道可用：生成模拟 external_userid 绑定并返回演示领奖入口；wework 通道拒绝 |
| GET | `/fawrs/qrcode/claim?c=&s=&uid=` | 免登录 | 历史/Mock 领奖页；wework 通道直接访问会提示从欢迎语进入，`uid` 不作为真实企微身份凭证 |
| GET | `/fawrs/qrcode/claim/ticket?token=` | 免登录 | 企微欢迎语签名票据入口；票据短期有效并绑定码和企微绑定记录 |
| GET | `/fawrs/qrcode/prizes?status=` | 免登录（顾客会话） | 当前顾客在本租户关联过的全部溯源码；无会话时尝试 OAuth，无法授权则提示重新扫码；不接受 customerId/codeId 冒充身份 |
| GET | `/fawrs/qrcode/claim/result?codeId=` 或 `?token=` | 免登录（会话/票据） | 返回 `status/statusText/channelStatus/amountFen/packageInfo`；非当前顾客绑定返回 HTTP 403，金额和支付确认参数仅对领取/支付绑定顾客返回 |
| POST | `/fawrs/qrcode/claim/do` | 免登录 | 执行领取（`token` 或 Mock 的 c/s/uid；企微关系+活动/奖池/预算/退货校验+原发放单状态机；不按人限领） |
| GET/POST | `/fawrs/qrcode/wework/callback?tenantId=` | 免登录 | 企微回调（GET=URL 验证 echostr 解密原样返回；POST=事件解密 add_external_contact→欢迎语推送，异常答 success 防重推） |
| POST | `/fawrs/qrcode/wx-transfer/callback/{tenantId}` | 免登录（微信支付签名） | 新版商家转账回调：时间戳/RSA 验签、AES-GCM 解密、商户/AppID/金额核对、`tenant_id+event_id` 幂等，并按原商户单号查单推进 |
| GET | `/fawrs/qrcode/wework/oauth?code=&state=` | 免登录 | 消费一次性 state，换取 external_userid、建立/复用顾客与当前码关系、写入 HttpOnly 会话 Cookie，再回跳当前码领奖页；state 防重放 |

## 小程序代发管理（平台总后台，perms fawrs:platform:wechatopen）

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/fawrs/platform/wechatopen/release/commit/{tenantId}` | 提交草稿（codemgmtReady→wxa/commit 真实上传模板+ext.json，draftId=REAL-版本号；否则 Mock） |
| POST | `/fawrs/platform/wechatopen/release/submit-audit/{tenantId}` | 提交审核（真调 wxa/submit_audit，item_list 自动组装，auditId 存真实） |
| POST | `/fawrs/platform/wechatopen/release/publish/{tenantId}` | 发布（真调 wxa/release；或审核通过事件 autoRelease 自动发布） |
| POST | `/fawrs/platform/wechatopen/release/undo-audit/{tenantId}` | 撤销审核（真调 wxa/undocodeaudit → draft 清 auditId） |
| GET | `/fawrs/platform/wechatopen/release/qrcode/{tenantId}` | 体验版二维码（base64 PNG；仅真实通道） |
| GET | `/fawrs/platform/wechatopen/release/audit-status/{tenantId}` | 审核状态实时查（wxa/get_auditstatus：0成功1驳回2审核中3队列4撤回） |
| GET | `/fawrs/platform/wechatopen/templates` | 平台模板库/草稿箱核对（codemgmtReady+configuredTemplateId+draftList/templateList） |

## 销售单据（批发商后台）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/fawrs/sale/list` | 后台 |  |
| GET | `/fawrs/sale/return/list` | 后台 | 退货单分页（批发商后台-退货管理） |
| GET | `/fawrs/sale/return/{id}` | 后台 | 退货单详情（含明细与原单号） |
| GET | `/fawrs/sale/{id}` | 后台 |  |

## 店员管理（批发商后台）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| PUT | `/fawrs/org/salesperson/default/{storeId}/{id}` | 后台 |  |
| PUT | `/fawrs/org/salesperson/profile/{storeId}/{id}` | 后台 | 保存 `wecomUserId/wecomQrUrl` 领奖企微资料 |
| GET | `/fawrs/org/salesperson/list/{storeId}` | 后台 |  |
| PUT | `/fawrs/org/salesperson/reset-password/{storeId}/{id}` | 后台 |  |
| PUT | `/fawrs/org/salesperson/status/{storeId}/{id}/{status}` | 后台 |  |
| POST | `/fawrs/org/salesperson/{storeId}` | 后台 |  |

## 商家管理（批发商后台）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| POST | `/fawrs/org/merchant` | 后台 |  |
| PUT | `/fawrs/org/merchant` | 后台 |  |
| GET | `/fawrs/org/merchant/list` | 后台 |  |
| PUT | `/fawrs/org/merchant/reset-password/{id}` | 后台 |  |
| PUT | `/fawrs/org/merchant/status/{id}/{status}` | 后台 |  |
| GET | `/fawrs/org/merchant/{id}` | 后台 |  |

## 门店管理（批发商后台）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| POST | `/fawrs/org/store` | 后台 |  |
| PUT | `/fawrs/org/store` | 后台 |  |
| GET | `/fawrs/org/store/list` | 后台 |  |
| PUT | `/fawrs/org/store/reset-password/{id}` | 后台 |  |
| PUT | `/fawrs/org/store/status/{id}/{status}` | 后台 |  |
| PUT | `/fawrs/org/store/claim-owner/{storeId}/{id}` | 后台 | 设置店长账号默认领奖归属；普通新增/编辑接口忽略 `accountSalespersonId` |
| GET | `/fawrs/org/store/{id}` | 后台 |  |

## 门店端-营业员管理（门店账号全权管理；店员仅可查在岗列表用于报单归属）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| POST | `/store-api/org/salesperson` | 门店端 | 新增店员（仅门店账号） |
| PUT | `/store-api/org/salesperson/default/{id}` | 门店端 | 设为默认店员（仅门店账号） |
| GET | `/store-api/org/salesperson/list` | 门店端 | 本店店员列表：store 看全部（管理）；staff 仅看在岗（报单归属选择） |
| GET | `/store-api/org/store/list` | 商家 | 当前商家名下启用门店，用于代报选择 |
| PUT | `/store-api/org/salesperson/reset-password/{id}` | 门店端 | 重置店员密码（仅门店账号） |
| PUT | `/store-api/org/salesperson/status/{id}/{status}` | 门店端 | 停用(软删)/启用（仅门店账号） |

## 第三方集成状态（平台后台；核对各域当前实现：mock/disabled/真实厂商）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/fawrs/integration/status` | 后台 |  |

## 平台总后台-租户计费（开户/停用恢复/计费参数/手动充值/流水/支付单/运营报表）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/fawrs/platform/flow/page` | 后台 | 计费流水（跨租户） |
| GET | `/fawrs/platform/ops/stats` | 后台 | 运营报表 |
| GET | `/fawrs/platform/pay-order/page` | 后台 | 支付订单（跨租户） |
| POST | `/fawrs/platform/recharge/manual` | 后台 | 手动充值（线下收款，写流水 + 操作人审计） |
| GET | `/fawrs/platform/tenant/list` | 后台 | 租户列表（含余额与计费参数） |
| POST | `/fawrs/platform/tenant/open` | 后台 | 开户（自动建计费账户 + `前缀@企业编号` 管理员，前缀默认 admin、可修改 + 计费参数继承平台默认值） |
| PUT | `/fawrs/platform/tenant/{tenantId}/billing-params` | 后台 | 租户计费参数（平台代管） |
| PUT | `/fawrs/platform/tenant/{tenantId}/status/{status}` | 后台 | 停用/恢复租户 |

## 平台总后台·通知管理（发送记录/失败重发/租户接收人配置）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/fawrs/platform/notify/page` | 后台 | 发送记录分页（跨租户；可按租户/场景/通道/状态筛选） |
| GET | `/fawrs/platform/notify/receiver/{tenantId}` | 后台 | 查看租户接收人 |
| PUT | `/fawrs/platform/notify/receiver/{tenantId}` | 后台 | 配置租户接收人（openid/手机号） |
| POST | `/fawrs/platform/notify/resend/{logId}` | 后台 | 失败重发（任意租户） |

## 平台总后台-充值档位（CRUD + 上下架）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| POST | `/fawrs/platform/package` | 后台 |  |
| PUT | `/fawrs/platform/package` | 后台 |  |
| GET | `/fawrs/platform/package/page` | 后台 |  |
| PUT | `/fawrs/platform/package/status/{id}/{status}` | 后台 | 上架/下架 |

## 平台总后台·厂家管理（厂家开户/关联批发商/停用恢复）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/fawrs/platform/factory/list` | 后台 | 厂家列表（含登录租户 + 名下批发商） |
| POST | `/fawrs/platform/factory/open` | 后台 | 厂家开户（建厂家档案 + 厂家登录租户） |
| DELETE | `/fawrs/platform/factory/{factoryId}/link/{tenantId}` | 后台 | 解除关联 |
| POST | `/fawrs/platform/factory/{factoryId}/link/{tenantId}` | 后台 | 关联批发商到厂家名下 |
| PUT | `/fawrs/platform/factory/{factoryId}/status/{status}` | 后台 | 停用/恢复厂家 |

## 平台配置中心（总后台）：

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/fawrs/platform/config` | 后台 | 配置总览：键值配置 + 集成状态 |
| PUT | `/fawrs/platform/config/{key}` | 后台 | 保存配置项（upsert） |

## 门店端-OCR 报销售（拍吊牌识别 → 草稿，不落库；确认后与扫码共用提交流程）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| POST | `/store-api/ocr/recognize` | 门店端 | 吊牌识别：原图留存备查 + 返回结构化草稿（全部字段可人工修改） |

## 微信第三方平台事件接收（component_verify_ticket/授权通知；免登录，真实环境为加密 XML，开发期明文 JSON）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| POST | `/fawrs/wechatopen/notify` | 免登录 |  |

## 平台总后台·小程序代发（品牌配置/授权托管/代发布流水线）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| DELETE | `/fawrs/platform/wechatopen/authorizer/{tenantId}` | 后台 | 解除授权 |
| GET | `/fawrs/platform/wechatopen/authorizer/{tenantId}` | 后台 | 授权方详情（token 脱敏） |
| GET | `/fawrs/platform/wechatopen/brand/{tenantId}` | 后台 |  |
| PUT | `/fawrs/platform/wechatopen/brand/{tenantId}` | 后台 |  |
| GET | `/fawrs/platform/wechatopen/ext-json/{tenantId}` | 后台 | ext.json 预览 |
| POST | `/fawrs/platform/wechatopen/mock-authorize/{tenantId}` | 后台 | Mock 授权（模拟租户扫码 + 微信回调全流程；仅 mock provider） |
| POST | `/fawrs/platform/wechatopen/preauth/{tenantId}` | 后台 | 预授权链接（发给租户扫码） |
| POST | `/fawrs/platform/wechatopen/release/commit/{tenantId}` | 后台 |  |
| GET | `/fawrs/platform/wechatopen/release/current/{tenantId}` | 后台 |  |
| GET | `/fawrs/platform/wechatopen/release/history/{tenantId}` | 后台 |  |
| POST | `/fawrs/platform/wechatopen/release/publish/{tenantId}` | 后台 |  |
| POST | `/fawrs/platform/wechatopen/release/reject/{tenantId}` | 后台 | Mock 审核驳回（联调用） |
| POST | `/fawrs/platform/wechatopen/release/submit-audit/{tenantId}` | 后台 |  |

## 业务工作台（批发商后台首页）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/fawrs/workbench/stats` | 后台 |  |

## 批发商销售大屏（批发商后台）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/fawrs/screen/stats` | 后台 | 大屏实时聚合（5s 缓存；前端 5s 轮询） |

## 销售报表（批发商后台）：趋势/排行/占比/销售单导出

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| POST | `/fawrs/report/export` | 后台 | 销售单导出（FastExcel） |
| GET | `/fawrs/report/rank` | 后台 | 排行（dimension: store门店/product商品/salesperson营业员） |
| GET | `/fawrs/report/share` | 后台 | 占比（TOP5 + 其他；dimension: store/product） |
| GET | `/fawrs/report/trend` | 后台 | 按日趋势（缺失日期补零） |

## 商品资料（企业后台）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| POST | `/fawrs/product` | 后台 | 手工新增/编辑商品、SKU 与条码 |
| GET | `/fawrs/product/list` | 后台 | 商品分页 |
| PUT | `/fawrs/product/status/{id}/{status}` | 后台 | 停用/启用 |
| GET | `/fawrs/product/{id}` | 后台 | 商品、SKU 与条码详情 |
| GET | `/fawrs/product/import/template` | 后台 | 下载固定 14 列新增导入模板 |
| POST | `/fawrs/product/import` | 后台 | Excel 仅新增导入；按 SKU 分组容错，返回成功/失败/跳过及行号错误 |

## 门店端-商品（扫码命中）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/store-api/product/barcode/{barcode}` | 门店端 | 条码查 SKU + 商品（扫码即报：命中即精确到色码） |

## 批发商后台·ERP 对接（配置 → 测试 → 启用 三步引导 + 同步日志 + 手动重推 + 接口文档下载）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/fawrs/erp/config` | 后台 | 查询本租户 ERP 配置（AppSecret 脱敏：只回是否已设置） |
| PUT | `/fawrs/erp/config` | 后台 | 保存配置（appSecret 留空 = 保持不变） |
| GET | `/fawrs/erp/doc` | 后台 | 下载《ERP 对接标准接口文档》（Markdown） |
| GET | `/fawrs/erp/sync/page` | 后台 | 同步日志分页（本租户） |
| POST | `/fawrs/erp/sync/re-push/{id}` | 后台 | 手动重推（仅本租户日志） |
| POST | `/fawrs/erp/test` | 后台 | 测试商品查询（配置 → 测试 引导第二步；成功记录 lastTestTime） |

## 厂家端（Web）：全国看板 / 关联批发商 / 代充值（厂家代付）/ 厂家大屏

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/fawrs/factory/dashboard` | 后台 | 全国看板：KPI + 分省聚合 + 分批发商聚合 + 30 天趋势 |
| GET | `/fawrs/factory/packages` | 后台 | 可选充值档位（与批发商端同源） |
| GET | `/fawrs/factory/pay-order/{orderNo}` | 后台 | 代付单状态轮询（仅本厂家代付单） |
| GET | `/fawrs/factory/pay-orders` | 后台 | 代付记录（本厂家） |
| POST | `/fawrs/factory/recharge` | 后台 | 代充值下单（厂家代付：到账目标批发商账户；payer_factory_id 留痕） |
| GET | `/fawrs/factory/screen/stats` | 后台 | 厂家大屏聚合（地图下钻 + 所属批发商） |
| GET | `/fawrs/factory/tenants` | 后台 | 关联批发商列表（今日件数/余额/门店数） |

## 批发商计费充值（批发商后台 + 续费 H5 共用）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/fawrs/billing/flows` | 后台 | 计费流水分页 |
| GET | `/fawrs/billing/overview` | 后台 | 计费总览：余额 + 生效参数 + 是否厂家代付 |
| GET | `/fawrs/billing/packages` | 后台 | 上架充值档位 |
| GET | `/fawrs/billing/pay-order/{orderNo}` | 后台 | 支付单状态轮询 |
| GET | `/fawrs/billing/pay-orders` | 后台 | 充值记录分页 |
| POST | `/fawrs/billing/recharge/{packageId}` | 后台 | 创建充值支付单（有厂家时拒绝自付：应由厂家代付） |
| PUT | `/fawrs/billing/threshold` | 后台 | 提醒阈值自调（平台范围内） |

## 支付回调（免登录：微信服务器回调 + 开发期 Mock 回调）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| POST | `/fawrs/pay/mock-notify` | 免登录 | 开发期 Mock 回调（仅 provider=mock 可用，模拟微信服务器通知到账） |
| POST | `/fawrs/pay/notify` | 免登录 | 微信支付结果回调（APIv3：验签 + 解密 + 幂等到账） |

## V36 逐码退货与售后中心

### 门店端退货

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| POST | `/store-api/sale/return/scan` | 门店店长/店员 | 校验退货码并回显所属订单明细，不改变状态；请求 `{orderId, content}`，`content` 支持完整签名 URL 或直接码值 |
| POST | `/store-api/sale/return` | 门店店长/店员 | 提交部分退货或整单作废；部分退货的每个码管理明细传 `{orderItemId, qty, traceCodes}`，`qty` 必须等于码数；整单作废不传码列表，由服务端处理全部当前可退码 |
| GET | `/store-api/sale/{id}` | 门店/店员/商家 | 销售详情新增 `qrcodes[]`：`linkId/orderItemId/codeId/uniqueValue/cycleId/cycleNo/cycleStatus/rewardOutcome/returned`，供门店判断逐码退货或历史数量退货 |

退货码必须属于原订单明细和当前销售周期；重复、跨订单、跨明细、已退货、处理中或结果未知的支付都会被拒绝。历史订单没有精确码关系时保留数量退货兼容路径，但售后记录标记为非精确码级退货。

### 企业后台售后中心

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/fawrs/after-sale/list` | `fawrs:afterSale:list` | 退货单分页；支持 `returnNo/orderNo/codeValue/storeId/merchantId/staffId/rewardOutcome/startDate/endDate`，按商家/门店数据范围过滤；每单返回码级 `codes[]` 和 `legacyQuantity` |
| GET | `/fawrs/after-sale/{returnId}` | `fawrs:afterSale:list` | 退货单、原退货明细、码级周期/支付信息和人工操作日志 |
| GET | `/fawrs/after-sale/export` | `fawrs:afterSale:export` | 按当前筛选导出码级售后明细；历史数量退货按汇总行导出 |
| POST | `/fawrs/after-sale/reactivate` | `fawrs:afterSale:handle` | 人工重新激活符合条件的历史已领奖已退货码；请求 `{codeId, reason}`，原因 5–500 字，写操作审计，不删除旧支付/领取记录 |

`reactivate` 不用于正常新订单退货后的再次销售；正常流程由门店退货将码恢复未上报，下次上报自动创建下一周期。售后页的 `reactivatable=true` 仅表示满足历史异常码的基础状态条件，提交时服务端仍会复核支付、锁和数据权限。

## V37 售后风险中心

只有“成功领奖后退货”写入风险事件，未领奖退货不进入该统计。码、店员、门店三个维度独立归并；预警保存触发时的动作和通知通道快照。

| 方法 | 路径 | 鉴权 / 权限 | 说明 |
|---|---|---|---|
| GET | `/fawrs/risk/alerts` | `fawrs:risk:list` | 预警分页；支持 `type/status/keyword/startDate/endDate`，按 `UserScope` 过滤关联事件 |
| GET | `/fawrs/risk/alerts/{id}` | `fawrs:risk:list` | 预警、可见退货证据、脱敏通知投递和审计；跨门店预警只有具备全部关联数据范围者可解除 |
| POST | `/fawrs/risk/alerts/{id}/release` | `fawrs:risk:handle` | 管理员解除，请求 `{reason}`；原因必填且不超过 500 字 |
| POST | `/fawrs/risk/alerts/{id}/link` | `fawrs:risk:handle` | 生成新的一次性手机处理链接；旧链接随即失效，只返回后端相对路径 |
| GET/PUT | `/fawrs/risk/config` | `fawrs:risk:config` | 读取/保存企业级阈值、窗口、动作、通知通道、短信升级和链接时长；要求全部商家数据范围 |
| GET/POST | `/fawrs/risk/recipients` | `fawrs:risk:recipient` | 负责人列表/新增或编辑；按所选通道校验 userid、openid 或手机号；要求全部商家数据范围 |
| DELETE | `/fawrs/risk/recipients/{id}` | `fawrs:risk:recipient` | 删除负责人，历史通知投递保留 |
| GET | `/fawrs/risk/handle/{token}` | 免登录 | 手机核实页；响应 `no-store`，不加载管理端登录布局 |
| GET | `/fawrs/risk/handle/{token}/detail` | 免登录 token | 公开只读详情，仅返回白名单字段；不返回 token 哈希、租户、IP、UA、openid 等 |
| POST | `/fawrs/risk/handle/{token}` | 免登录 token | 负责人提交 `{reason}` 解除；token 校验、一次性使用、过期和审计均在服务端完成 |

`NOTIFY` 动作关闭时不生成外部通知，也不执行短信升级；站内风险中心仍保留预警。码维度 `FREEZE_CODE_CLAIM` 暂停该码领奖；店员维度 `BLOCK_NEW_CLAIMS` 只拦截预警产生后新上报的周期，不追溯预警前已上报的码。佣金冻结动作仅保存规则，实际佣金结算/冲正由后续佣金模块执行。

上线前先执行 `deploy/qrcode-v37-preflight.sql`，六个风险表和菜单 `9015/901501/901502/901503` 的预检结果应为空；再执行 `V37__after_sales_risk_center.sql`。迁移只自动授予企业 `admin` 角色和套餐 `900001`，商家、店长、店员默认无风险菜单。
