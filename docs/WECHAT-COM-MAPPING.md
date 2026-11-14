# 企业微信 / 企业支付（活码领奖链路）接口映射表

> 博翔零售快速报销售系统（FA-WSRS）· 博翔软件
> 版本：v1.0（2026-10-08）　适用：M11 一物一码领奖链路（租户级微信凭证，PRD §18.7/§18.9）
> 本文是 M11-11.7 交付物：加企微回调 ↔ 绑定 ↔ 消息推送 ↔ 红包发放 四接口契约与字段映射。
> ⚠️ 凭证开发期留空 = Mock 降级（模拟加企微回调/欢迎语/发放成功）；标注「待真实账号确认」的项
> 以拿到企业微信/微信支付真实账号后的实测为准，届时只改本文档与适配器层常量，业务代码不动。

## 0. 链路与凭证总览

```
顾客扫活码 → 落地 H5（厂家企微主体域名）→ 添加企业微信（「联系我」活码）
  → ① 加企微回调感知 → ② 绑定 external_userid ↔ 唯一码
  → ③ 欢迎语/客户联系消息推领奖链接 → 企微内打开领奖页（企微 OAuth 拿 external_userid）
  → 四重校验 → ④ 红包发放（企业红包 / 备选商家转账到零钱）
```

| 层 | 凭证 | 存储 | 用途 |
|---|---|---|---|
| 平台级（既有，M7） | 微信支付商户号/公众号/短信/OCR/第三方平台 | `application-*.yml` 环境变量 | SaaS 计费充值、欠费提醒、小程序代发 |
| **租户级（本文）** | 企微 corpid + 应用 secret + 企业支付商户号 + APIv3 密钥 + 「联系我」config_id | `tenant_wework_config`（AES） | 活码领奖四接口 |

- 管理入口：企业后台「企业业务 → 企微凭证」（perms `fawrs:wework:config`，子账号不可见，PRD §18.10）。
- 通道选择：`provider=mock`（默认，留空即 Mock）/ `wework`（四要素齐全判定 ready）。
- 代码位：`fawrs.qrcode.gateway`（RedpackGateway 契约 / Mock / Wework 骨架 / RedpackService 路由）。

## 1. ① 加企微回调（客户联系事件推送）

| 项 | 契约 | 说明 |
|---|---|---|
| 接收端点 | `GET/POST /fawrs/qrcode/wework/callback?tenantId=X`（**已实现 M11-11.8**，已加 security.excludes） | GET=URL 有效性验证（验签+echostr 解密原样返回）；POST=事件推送（解密→add_external_contact→欢迎语，异常答 success 防重推）；按 ?tenantId 路由租户 |
| 回调配置位 | 企微管理后台 → 客户联系 → 客户 →「联系我」→ 回调配置（URL/Token/EncodingAESKey） | **已落地 V19**：`tenant_wework_config` 补 `callback_token`/`callback_aes_key_enc`/`agent_id`，配置入口=租户后台「企微凭证」页 |
| 解密 | AES-256-CBC（EncodingAESKey + corpid 校验），企微回调 SDK 标准 | **已实现**：复用 M7 `WXBizMsgCrypt`（企微密文尾 receiveid=corpid） |
| 关键事件 | `change_type=add_external_contact`（添加外部联系人） | `external_userid`、`state`（「联系我」渠道参数）、`welcome_code` |
| Mock 现状 | `GET /fawrs/qrcode/wework/mock-add` 生成 `wmock`+随机 uid 绑定 `qrcode_wework_bind` | 真实接入后由回调替代，Mock 端点保留作演练 |

## 2. ② 绑定（external_userid ↔ 唯一码）

| 方案 | 契约 | 状态 |
|---|---|---|
| A（首选） | 「联系我」活码 **state 参数**带唯一码（或批次渠道码），①回调事件原样带回 state → 直接绑定 | 待真实账号确认 state 长度上限（企微文档 128 字节内） |
| B（兜底） | 回调取 `welcome_code` → 调「发送新客户欢迎语」前记录 external_userid ↔ 最近落地页码（时序关联） | 弱关联，仅作兜底 |
| C | unionid 关联（同主体微信开放平台绑定后，落地页微信 OAuth openid→unionid ↔ 企微 external_userid→unionid） | 需同主体开放平台绑定，待真实账号确认 |

- 落库：`qrcode_wework_bind`（tenant_id/code_id/unique_value/external_userid）；无 uk（同码可多联系人添加），领奖绑定前置校验+限领兜底防重。

> **落地说明（M11-11.8）**：实际采用 **OAuth 自动绑定**（不依赖 state/unionid）——领奖页无 uid 且 msgReady 时 302 企微网页授权（snsapi_privateinfo+agentid，state=c.s），回跳 getuserinfo 取 external_userid 即自动绑定码（扫过码+企微内打开即成立，幂等）。「联系我」二维码固定无法带码，回调欢迎语只发引导文案（请用企微扫一扫再扫商品二维码进入领奖）。方案 A/B/C 保留作后续增强参考。

## 3. ③ 消息推送（欢迎语 / 客户联系消息）

| 项 | 契约 | 说明 |
|---|---|---|
| 欢迎语（首选） | `POST /cgi-bin/externalcontact/send_welcome_msg?access_token=` `{welcome_code, text:{content}, attachments:[{msgtype:"link", link:{title, url}}]}` | url=领奖页 `/fawrs/qrcode/claim?c=&s=&uid=`（uid=external_userid） |
| 客户联系消息（补充） | `POST /cgi-bin/externalcontact/add_msg_task`（企业群发单聊消息） | 欢迎语未配置时补推，频控待真实账号确认 |
| access_token | `GET /cgi-bin/gettoken?corpid=&corpsecret=` → 7200s，集中缓存（单租户单 token，过期前 5min 刷新；42001 强制重取一次） | 契约常量，WeworkRedpackGateway 骨架注释同源 |
| 领奖页 OAuth | 企微内打开 → `oauth2Authorize`（agentid）→ `getuserinfo` → `external_userid` | Mock 以 `uid` 参数模拟，真实接入换成 OAuth 回跳 |

## 4. ④ 红包发放（企业微信企业红包 / 备选商家转账到零钱）

### 首选：企业微信企业红包（external_userid 直达零钱）

| 项 | 契约 | 说明 |
|---|---|---|
| 路径 | `POST https://qyapi.weixin.qq.com/cgi-bin/sendworkredpack?access_token=` | |
| 商户单号 | `mch_billno` = `QR{activityId}{codeId}{yyyymmdd}`（幂等键，重发同号=幂等成功） | claim_log.channel_order_no 落此值 |
| 金额 | `total_amount`（分，≥100） | 活动 reward_rule 计算值 |
| 收款人 | `external_userid`（原文，非脱敏） | doClaim 传 uid 原文 |
| 商户号 | `mch_id`（企业支付商户号）+ `wxxspay_appid`（企微支付应用 id，**待真实账号确认来源**） | tenant_wework_config |
| 签名 | 微信支付商户签名（APIv3 密钥/证书，按企微红包接口要求，**待真实账号确认算法版本**） | 契约常量 |
| 文案 | `act_name`（活动名 ≤32 字节）/`wishing`（祝福语）/ `scene_id`（场景） | 合规文案见 PRD §18.11 |
| 关键错误码 | 0=成功；42001=token 失效（重取重试一次）；301002=商户号余额不足（FAIL+告警）；**重复 mch_billno=幂等成功** | 重试仅对网络超时/5xx；业务失败不重试 |

### 备选：微信支付商家转账到零钱（v3）

| 项 | 契约 | 说明 |
|---|---|---|
| 路径 | `POST https://api.mch.weixin.qq.com/v3/transfer/batches` | 需 unionid/openid 关联（方案 C 配套） |
| 场景 | 企微红包不可用时降级通道 | channel=wx_transfer |

- 防重（既有，M11-11.5/11.6 已落地）：码状态机原子翻转（`UPDATE ... WHERE status='1'`）+ claim_log 成功唯一约束（success_uk=唯一值）+ 每用户限领计数，三重兜底；并发由 DB 唯一约束兜底拒绝。
- 对账：claim_log（channel/channel_order_no/amount_fen）↔ 企微商户平台账单日终对账；发放失败独立留痕（recordSendFail）进补偿重试队列（**补偿任务待真实通道接入后实现**）。

## 5. 待真实账号确认清单

| # | 事项 | 影响 |
|---|---|---|
| 1 | 企业微信「客户联系」权限 + secret 归属应用（客户联系 secret 还是自建应用 secret） | ①③接口 token 来源。**11.8 已按自建应用 secret 实现**（agentid 入配置），真实账号验证待部署 |
| 2 | 回调 Token/EncodingAESKey 及 IP 白名单 | ①回调可用性。**配置列已补 V19**，IP 白名单待部署后按服务器出口 IP 登记 |
| 3 | 「联系我」state 参数长度/字符集上限 | ②绑定方案 A 可行性。**11.8 已绕开**——OAuth 自动绑定不依赖 state |
| 4 | 企业支付商户号与企微主体一致性、红包功能开通（企业付款到零钱/企业红包资质） | ④通道可用性 |
| 5 | 红包签名算法版本（APIv3 密钥 vs 商户证书）与 `wxxspay_appid` 来源 | ④报文组装 |
| 6 | 同主体是否绑微信开放平台（unionid 打通） | ②方案 C / 备选通道 |
| 7 | 落地/领奖 H5 域名（企微可信域名 + 网页授权域名） | `fawrs.integration.qrcode.claim-base-url` 生产值 |

## 6. 三步演练（切换验证，留证）

```bash
# 1) 凭证留空（provider=mock）→ 通道核查 tenant-wework 应 OK（mock 降级）
curl -s "http://127.0.0.1:8081/fawrs/platform/integration/check?tenantId=100001" \
  -H "clientid: e5cd7e4891bf95d1d19206ce24a7b32e" -H "Authorization: Bearer <平台token>"

# 2) 配置 wework 四要素（假凭证）→ ready=true，发放走「契约先行降级 Mock」告警日志；核查应 OK 并注明契约先行

# 3) 真凭证到位 → 实现 WeworkRedpackGateway 真实调用后：核查 OK（gettoken 真实可达）+ 小额实发一单验收
```

### 演练留档（2026-10-08，本机 8081 dev 实测）

- **第一步 留空**：`tenant-wework[100001] | provider=mock | OK | mock 通道（活码领奖全程模拟发放，留空即降级）` ✓
- **第二步 假 wework 四要素**：`tenant-wework[100001] | provider=wework | OK | wework 凭证齐全（契约先行：…当前降级 Mock 并告警）` ✓；领奖链路实测：上报 6900000000010003 → Mock 加企微 → 领取成功，`claim_log channel=mock / orderNo=MOCK202610081036077376 / 100 分`；服务端 WARN 日志：`[活码领奖] 企微通道未就绪降级 Mock tenant=100001 err=企业微信红包通道契约先行，待真实凭证接入（11.7）` ✓
- **第三步 真链路**：待真实凭证（本表 §5 清单第 1/4/5 项），到位后按上文脚本验收并回填留档。
