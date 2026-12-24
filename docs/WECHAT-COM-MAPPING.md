# 企业微信与企业红包接口映射（一物一码领奖）

> 版本：v2.0（2026-12-06）
> 适用：企业租户自有企微、商户号和红包资金。真实接口已按官方报文接入，并通过本地 HTTP 桩与签名向量测试；生产上线前仍需用真实凭证完成小额验收。

## 1. 当前闭环

```text
店员提交销售上报
  → 溯源码 status=1（已上报）
顾客扫码进入企业 H5，创建临时加微意图
  → 企微「联系我」回调携带 state/external_userid/welcome_code
  → 系统绑定码、企微外部联系人与领奖资格
  → 欢迎语发送签名领奖票据链接
  → 顾客确认领取
  → external_userid 转微信 openid（AES 加密缓存）
  → 冻结活动预算、创建支付单、锁定溯源码
  → 企业微信红包发送接口
  → 原商户单号查询推进 PROCESSING/UNKNOWN/SUCCESS/FAILED
  → 成功后溯源码 status=2（已领奖）并写领取记录
```

扫码本身不改状态；只有提交销售上报才把码从 `0` 改为 `1`。只有明确红包成功才改为 `2`。

## 2. 平台与租户配置边界

| 层级 | 配置 | 用途 |
|---|---|---|
| 平台 | 平台微信支付、公众号、短信、OCR、OSS、第三方平台等 | SaaS 运营、计费、平台通知和小程序代开发；不得替租户发红包 |
| 租户 | `corpid`、客户联系应用 secret/agentid、回调 Token/AESKey、接待成员 | 加微、回调、欢迎语和 openid 转换 |
| 租户 | 支付应用 `payAgentId`、支付应用 secret、`mchId`、APIv2 密钥、PKCS12 商户证书及密码 | 企业红包签名和双向 TLS |

敏感字段使用 `fawrs.integration.qrcode.secret-key` 对应密钥 AES 加密后入库。证书只存加密字节，不写磁盘、不进仓库。

`provider=mock` 仅用于显式演示和测试。`provider=wework` 时材料不全直接报错，**不会静默降级为 Mock**。APIv3 密钥字段仍保留用于其他微信支付能力，但本企业红包接口使用 APIv2 签名，不使用 APIv3。

## 3. 加微、绑定与领奖票据

| 能力 | 接口/入口 | 当前实现 |
|---|---|---|
| 临时联系我二维码 | `POST /cgi-bin/externalcontact/add_contact_way` | 每个码创建独立意图，`state` 为随机值，数据库只存 SHA-256 哈希 |
| 企微回调 | `GET/POST /fawrs/qrcode/wework/callback?tenantId={tenantId}` | 验签、AES 解密；处理 `add_external_contact`，按 state 绑定 |
| 欢迎语 | `POST /cgi-bin/externalcontact/send_welcome_msg` | 发送 `/fawrs/qrcode/claim/ticket?token=...`，一次性 welcome_code 不重复使用 |
| 领奖页 | `GET /fawrs/qrcode/claim/ticket` | 票据包含租户、codeId、bindId、签名和过期时间 |
| 执行领取 | `POST /fawrs/qrcode/claim/do` | 只接受服务端票据中的 bindId/codeId，不信任请求传入的用户身份 |
| 旧 `c/s/uid` 入口 | `/fawrs/qrcode/claim`、`/claim/do` | `provider=wework` 时禁止使用，必须走欢迎语票据；Mock 模式保留演示兼容 |

绑定表为 `qrcode_wework_bind`，保存 `external_userid`、稳定哈希、`openid_enc` 和最近一次 `openid_error`。`external_userid_hash` 用于同一企业内跨码复用 openid 缓存；openid 不明文落库。

## 4. external_userid 转 openid

```http
POST https://qyapi.weixin.qq.com/cgi-bin/externalcontact/convert_to_openid?access_token=...
Content-Type: application/json

{"external_userid":"wm..."}
```

- 使用客户联系/自建应用的 `corpSecret` 获取 access_token，不是支付应用 secret。
- 返回 `openid` 后立即 AES 加密写入当前绑定，并供同租户相同 `external_userid_hash` 的后续绑定复用。
- 转换在创建支付单和冻结预算之前执行。网络失败不落支付单、不扣预算，顾客可重试。
- `wo` 开头的企微外部联系人官方明确不支持转换，直接提示“暂不支持领取，请使用微信用户身份扫码”，不调用红包接口。

## 5. 企业红包接口

### 5.1 发送

```http
POST https://api.mch.weixin.qq.com/mmpaymkttransfers/sendworkwxredpack
Content-Type: text/xml; charset=UTF-8
```

生产地址必须使用商户 PKCS12 证书建立双向 TLS；本地 HTTP 桩不加载证书。

| XML 字段 | 取值 |
|---|---|
| `mch_billno` | `mchId + yyyyMMdd + 10位发放单ID`，同一单永不更换 |
| `mch_id` | 租户微信支付商户号 |
| `wxappid` | 企业微信 `corpid` |
| `agentid` | 租户支付应用 agentid |
| `re_openid` | 转换得到的微信 openid，不是 external_userid |
| `total_amount` | 红包金额，单位分 |
| `act_name` | 活动名，按 UTF-8 字节截断 |
| `wishing` | 合规祝福语 |
| `remark` | 商品溯源扫码领奖备注 |
| `scene_id` | 固定 `PRODUCT_1` |
| `nonce_str` | 32 位以内随机串 |
| `workwx_sign` | 按下文企业微信签名规则生成 |
| `sign` | 按微信支付 APIv2 规则生成，**包含 `workwx_sign`** |

### 5.2 查询

```http
POST https://api.mch.weixin.qq.com/mmpaymkttransfers/queryworkwxredpack
```

查询报文字段为 `mch_billno`、`mch_id`、`appid`、`nonce_str`、`sign`。注意查询使用 `appid=corpid`，发送使用 `wxappid=corpid`。

`status=SENT/RECEIVED` 可判成功；`SENDING/PROCESSING` 保持处理中；`FAILED/REFUND*` 判失败；其他或缺失状态保持未知，继续按原单号查询。

### 5.3 签名规则

`workwx_sign` 只使用以下 7 个字段，按参数名 ASCII 升序排列：

```text
act_name, mch_billno, mch_id, nonce_str, re_openid, total_amount, wxappid
```

拼接为 `k1=v1&k2=v2...&secret={支付应用secret}`，MD5 后转大写。`agentid`、`wishing`、`remark`、`scene_id` **不参与** `workwx_sign`。

普通 `sign` 的规则：

1. 剔除 `sign`、空值和 null；
2. 其余非空字段全部参与，**包括 `workwx_sign`**；
3. 按参数名 ASCII 升序拼接 `k=v`；
4. 追加 `&key={APIv2密钥}`；
5. MD5 后转大写，UTF-8 编码。

签名测试向量已固定在 `WeworkRedpackGatewayTest`，其中包含官方 7 字段示例。密钥不得写入日志、测试报文或仓库。

## 6. 发放单、防重与错误分类

`qrcode_payment_order` 状态：

| 状态 | 含义 | 后续动作 |
|---|---|---|
| `PROCESSING` | 本地已建单，可能尚未请求，也可能结果未知 | 有 `request_time` 后只查询原单号 |
| `UNKNOWN` | 超时、5xx、空响应、XML 异常、`SYSTEMERROR`、`PROCESSING/SENDING` 等 | 按退避策略继续查询，不换单号、不重新付款 |
| `SUCCESS` | 发送或查询明确成功 | 码改为已领奖，写成功领取记录，停止查询 |
| `FAILED` | 余额、签名、参数、openid 等明确业务失败，或查询明确失败 | 释放码锁和本地占用额度；不得用原单号重付 |

创建支付单时在同一本地事务内校验活动时间/范围/限领、冻结预算、写入发放单并以条件更新锁定溯源码。远程 HTTP 调用不在数据库事务内。`mch_billno` 是全局幂等键；任何超时都不得生成新单号。

`NOTENOUGH` 保留明确错误码，后台应提示运营充值。日志只记录租户、发放单 ID、商户单号、错误码和脱敏原因，不记录 openid、密钥、证书或完整敏感报文。

## 7. 上线前真实凭证验收

1. 确认企微客户联系权限、回调 URL/Token/AESKey、可信域名和服务器出口 IP 白名单。
2. 确认支付应用 secret/agentid 与 `workwx_sign` 对应；历史“企业支付”系统应用按官方兼容说明处理。
3. 确认商户号已开通企业红包、余额和限额满足业务；PKCS12 证书及密码正确。
4. 使用 `wm` 开头且可转换的外部联系人做一笔最低 1 元（或后台配置的更高下限）的小额真实发放；再验证查询、重复点击、超时原单查询和后台对账。
5. `wo` 外部联系人、openid 与 appid 不匹配、余额不足分别验证错误提示和预算/码状态。

本地自动化只使用测试证书、假商户资料和 HTTP 桩，不会发起真实付款。

## 8. 已纠正的旧映射

旧文档中的 `qyapi.weixin.qq.com/cgi-bin/sendworkredpack`、直接给 `external_userid` 付款、`wxxspay_appid`、“APIv3 还是 APIv2 待确认”以及“契约先行并自动降级 Mock”均已失效。当前以本文的 `sendworkwxredpack`、`queryworkwxredpack`、`re_openid`、支付应用 secret + APIv2 签名和显式通道路由为准。

## 9. 新版商家转账（V34，与旧红包并存）

`tenant_wework_config.provider=wx_transfer` 时走微信支付 APIv3 新版商家转账，不使用旧“企业付款到零钱”或企微红包接口。支付单创建时固化 `channel=wx_transfer`、`mch_id`、`appid`、`transfer_mode` 和 `customer_id`，后续查询/回调按支付单通道处理，不受后台切换配置影响。存在 `PROCESSING/UNKNOWN` 支付单时，禁止切换 provider、商户号或转账模式。

| 用途 | 接口 |
|---|---|
| 逐笔确认转账 | `POST /v3/fund-app/mch-transfer/transfer-bills` |
| 首笔转账并取得免确认授权 | `POST /v3/fund-app/mch-transfer/transfer-bills/pre-transfer-with-authorization` |
| 已授权后转账 | `POST /v3/fund-app/mch-transfer/transfer-bills/transfer` |
| 按原商户单号查单 | `GET /v3/fund-app/mch-transfer/transfer-bills/out-bill-no/{out_bill_no}` |

请求使用 `appid`、`out_bill_no`、`transfer_scene_id`、`openid`、`transfer_amount`、`transfer_remark`、`notify_url` 和可选 `transfer_scene_report_infos`；本轮不传 `user_name`，因此不开放单笔达到 200000 分的奖项。平台最低金额默认 100 分且可配；租户单笔上限默认 20000 分，保存活动、奖池校验和实际下单均检查，实际额度以微信商户平台为准。

`ACCEPTED/PROCESSING/WAIT_USER_CONFIRM/TRANSFERING/CANCELING` 均为处理中；`SUCCESS` 才是成功；`FAIL/CANCELLED/CANCELED` 为明确失败；超时、`SYSTEM_ERROR`、5xx 和未知状态为 `UNKNOWN`。只有明确失败释放码锁、奖项和预算；处理中/未知/取消中继续占用，超过 24 小时也不能自动失败。`WAIT_USER_CONFIRM` 保存 `package_info`，H5 使用 `WeixinJSBridge.invoke('requestMerchantTransfer', {mchId, appId, package})` 拉起确认；前端回调只触发刷新/查单，绝不直接标记成功。

免确认授权按 `tenant_id + mch_id + appid + external_userid_hash + scene_id` 查找 `AUTHORIZED` 且未过期记录。首次创建 `qrcode_transfer_auth` 并生成 `AUTH + yyyyMMdd + 10位ID` 商户授权单号；只有明确成功才允许复用。授权失败、取消或未知均不能当作有效授权，也不能静默切回逐笔确认、旧红包或其他商户号。

回调地址：

```text
POST https://正式域名/fawrs/qrcode/wx-transfer/callback/{tenantId}
```

处理顺序：校验时间戳（5 分钟）、微信支付公钥签名和公钥 ID → APIv3 AES-GCM 解密 → 核对 `mchid/appid/out_bill_no/transfer_amount` → 以 `tenant_id + event_id` 幂等记录 → 按原商户单号查单推进。重复且已 `PROCESSED` 的事件直接返回成功；查单异常保持事件 `RECEIVED` 并返回非 2xx，由微信重试。全局请求日志会移除 `ciphertext`、私钥、APIv3 密钥、secret、openid 等敏感字段。

真实联调需确认 `convert_to_openid` 得到的 openid 与 `transfer_appid` 同主体/可归属，并分别完成逐笔确认 1 元、免确认首次授权和第二笔自动转账、重复回调、金额不符及原单查询。没有真实凭证时仅验证 Mock 与 HTTP 桩，不能视为资金联调通过。

## 10. 真实联调安全边界（2026-12-24）

- 生产配置 `FAWRS_INTEGRATION_WECHAT_MOCK_ALLOWED=false`（`application-prod.yml` 默认值）。关闭后，模拟加微、模拟出款、模拟第三方授权/发布、Mock 公众号发送以及 Mock 支付下单/查单/回调均明确返回 501；尤其不能接受无验签的 Mock 支付成功通知。
- 企微凭证页的“检测已保存的 corpid/secret”只验证 `gettoken`，用于排查 secret、corpid 和出口 IP 白名单；它不验证客户联系、`convert_to_openid`、OAuth 可信域名、欢迎语回调或任何付款权限，也不会发起转账。
- 微信第三方平台处于全网发布测试状态时，只能为后台登记的测试小程序完成授权和代发；`provider=wechat` 且缺少模板 ID、真实 `releaseApiBase` 时，不允许伪造草稿、审核或发布成功。
- 顾客领奖 H5 不依赖员工小程序页面。员工使用企业小程序/H5 报销售；顾客使用微信/企业微信打开溯源 H5，经“联系我”或企微 OAuth 识别身份后领奖。员工小程序与顾客 H5 的身份、Cookie 和权限互不混用。
- `unionid` 不能由第三方平台 Component AppID 推导，也不能假定企微外部联系人已有 UnionID。二级分销商城的员工绑定、顾客点击、关系新增核验和 UnionID 映射暂停实施；在商城能提供可核验的关系记录、时间字段和查询接口前，不得仅凭“同一分销员 + 时间窗”放行出款。
