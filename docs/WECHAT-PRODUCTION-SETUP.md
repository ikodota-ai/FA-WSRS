# 微信生态生产配置手册（V35）

> 适用域名：`https://fawrs.lanaoboxiang.com`。其他域名需同步替换领奖 H5、回调、授权回跳、小程序 request 合法域和 `releaseApiBase`。
>
> 本文只使用占位符，不记录真实 Secret、私钥、证书或客户数据。密钥不要发到聊天群、工单或 Git。

## 1. 先确定明天要开通到哪一步

| 目标 | 必需条件 | 可以先上线吗 |
|---|---|---|
| 商品、溯源码、标签打印、店员报销售 | 后端、Admin、H5、商品/门店/员工基础数据 | 可以，不依赖企微和付款 |
| 顾客加企微、员工归属校验、欢迎语领奖链接 | 已认证企业微信、客户联系权限、回调、可信域名、员工 `userid` | 可以先配置并真实测试，但先不要开启有预算的领奖活动 |
| 旧版企微现金红包 | 企微支付应用、商户号、APIv2、PKCS12 证书、余额和红包权限 | 未开通时不能用 Mock 冒充成功 |
| 新版商家转账到零钱 | 商户号、APIv3、商户私钥/序列号、微信支付公钥、转账场景和 AppID 绑定 | 未完成小额真实验收前，不对外承诺自动出款 |
| 平台第三方代发员工小程序 | 平台型第三方平台、模板、测试授权或全网发布、企业小程序管理员扫码 | 全网发布前只能服务后台登记的测试授权小程序 |

**推荐上线策略：**如果企微或商户材料未齐，先上线商品、发码、打印、报销售和数据查询；不要启用有现金预算的活动。员工端可先用 `https://fawrs.lanaoboxiang.com/h5/`，小程序作为后续发布渠道。

## 2. 配置到底放在哪里

| 配置 | 位置 | 作用范围 | 是否重启 |
|---|---|---|---|
| 第三方平台 Component AppID/Secret/Token/AESKey、模板 ID、`releaseApiBase` | 服务器 `/opt/fawrs/.env` | 整个 SaaS 平台，所有企业共用 | 修改后重启后端 |
| 平台 SaaS 充值微信支付、可选公众号、全局领奖域名 | `/opt/fawrs/.env` | 平台公共能力 | 修改后重启后端 |
| 平台「配置中心」 | 平台 Admin → 平台运营 → 配置中心 | 查看各通道状态、调整平台业务参数；**不是录入所有微信密钥的页面** | 业务参数页面保存；环境变量仍需重启 |
| 小程序品牌、企业授权、模板草稿、体验码、提审、发布 | 平台 Admin → 平台运营 → 小程序代发 | 按企业隔离 | 页面操作，无需重启 |
| 企微 corpid/secret、客户联系、员工接待、商户号、红包或转账凭证 | 企业 Admin → 企业业务 → 企微凭证 | 当前企业；资金和客户归属该企业 | 页面保存，无需重启 |
| 员工企微 `userid`、专属二维码、门店领奖默认 | 企业 Admin → 商家/门店 → 店员 → 领奖资料/设领奖默认 | 当前门店和员工 | 页面保存 |
| 企微后台的可信域名、回调、客户联系权限、IP 白名单 | 企业微信管理后台 | 当前企业 | 通常立即生效 |
| 商户号、APIv2/APIv3、证书、转账场景、AppID 绑定、余额 | 微信支付/商户平台 | 当前企业商户号 | 通常立即生效 |
| 第三方平台事件 URL、权限集、测试授权、全网发布 | 微信开放平台 | 平台型第三方应用 | 按微信审核/保存规则生效 |
| 小程序服务器域名、隐私指引、类目、成员 | 各企业小程序公众平台或第三方代设 | 当前企业小程序 | 按微信规则生效 |

**关键边界：**

- `000000` 是平台运营公司，不应拿它的企微/商户号给普通企业顾客发红包。
- 每个企业使用自己的企微和商户号；不要把 A 企业的 Secret、证书填到 B 企业。
- 第三方平台 Component AppID 是平台的；授权后每个企业自己的小程序 AppID、authorizer token 由系统按企业保存，不需要写入 `.env`。
- 平台 SaaS 充值支付只用于企业套餐/账户充值，**不用于顾客领奖**。
- 顾客领取的 `openid`、企微 `external_userid`、UnionID 是三种不同标识，不能互相填充。

## 3. 固定 URL 和回调

当前生产域名下使用以下地址；URL 中不要随意增加 `/admin`、`/h5` 或 `/prod-api`。

| 用途 | URL | 配置位置 |
|---|---|---|
| 店员 H5 | `https://fawrs.lanaoboxiang.com/h5/` | 浏览器访问 |
| 顾客溯源 H5 基址 | `https://fawrs.lanaoboxiang.com/fawrs/qrcode/r` | `.env` 的 `FAWRS_INTEGRATION_QRCODE_CLAIM_BASE_URL` |
| 企微事件回调 | `https://fawrs.lanaoboxiang.com/fawrs/qrcode/wework/callback?tenantId=<企业租户号>` | 每个企业自己的企微后台 |
| 企微 OAuth 回跳 | `https://fawrs.lanaoboxiang.com/fawrs/qrcode/wework/oauth` | 由领奖基址自动生成；企微可信域名填 `fawrs.lanaoboxiang.com` |
| 新版商家转账回调 | `https://fawrs.lanaoboxiang.com/fawrs/qrcode/wx-transfer/callback/<企业租户号>` | 转账请求自动携带；商户平台若要求登记则填同一地址 |
| 第三方平台授权事件 URL | `https://fawrs.lanaoboxiang.com/fawrs/wechatopen/notify` | 开放平台第三方平台开发配置 |
| 第三方平台消息与事件 URL | `https://fawrs.lanaoboxiang.com/fawrs/wechatopen/notify/$APPID$` | 开放平台；保留字面量 `$APPID$` |
| 第三方授权回跳 | `https://fawrs.lanaoboxiang.com/fawrs/wechatopen/landing` | `.env` 的 `AUTH_REDIRECT_URI`，并加入授权发起页域名 |
| 平台 SaaS 充值回调 | `https://fawrs.lanaoboxiang.com/fawrs/pay/notify` | 仅配置平台充值支付时使用 |

Nginx 已转发 `/fawrs/` 和 `/store-api/`，顾客 H5 由后端直接输出，不需要另外发布一个前端站点。

## 4. 平台 `.env`：全局微信配置

文件位置：`/opt/fawrs/.env`。它是隐藏文件，宝塔文件管理需开启“显示隐藏文件”。**只修改下列已有键或追加缺失键，不要用 `env.example` 整体覆盖。**

### 4.1 领奖全局安全项

```dotenv
FAWRS_INTEGRATION_WECHAT_MOCK_ALLOWED=false
FAWRS_INTEGRATION_QRCODE_CLAIM_BASE_URL=https://fawrs.lanaoboxiang.com/fawrs/qrcode/r
FAWRS_QRCODE_PAYMENT_QUERY_ENABLED=true
FAWRS_INTEGRATION_QRCODE_MIN_REDPACK_FEN=100
FAWRS_INTEGRATION_QRCODE_WEWORK_API_BASE=https://qyapi.weixin.qq.com
FAWRS_INTEGRATION_QRCODE_PAY_API_BASE=https://api.mch.weixin.qq.com
```

`FAWRS_INTEGRATION_QRCODE_SECRET_KEY` 必须沿用生产原值。更换后，已加密保存的企微 Secret、APIv3 密钥、商户私钥、证书和顾客身份信息可能无法解密。它不是“每次部署重新生成”的密钥。

生产不要把企微或支付 API Base 指向 `127.0.0.1`、HTTP 桩或 Mock 服务。

### 4.2 平台型第三方小程序

已审核通过的**平台型**应用使用其 Component AppID；此前的“定制化型”应用不能用于 `component_verify_ticket`、扫码授权、模板库和代发布流程。

```dotenv
FAWRS_INTEGRATION_MP_PROVIDER=wechat
FAWRS_INTEGRATION_MP_WECHAT_COMPONENT_APP_ID=<平台型第三方ComponentAppID>
FAWRS_INTEGRATION_MP_WECHAT_COMPONENT_APP_SECRET=<ComponentAppSecret>
FAWRS_INTEGRATION_MP_WECHAT_COMPONENT_TOKEN=<开放平台填写的消息校验Token>
FAWRS_INTEGRATION_MP_WECHAT_COMPONENT_AES_KEY=<43位EncodingAESKey>
FAWRS_INTEGRATION_MP_WECHAT_AUTH_REDIRECT_URI=https://fawrs.lanaoboxiang.com/fawrs/wechatopen/landing
FAWRS_INTEGRATION_MP_WECHAT_TEMPLATE_ID=<模板库template_id>
FAWRS_INTEGRATION_MP_WECHAT_TEMPLATE_DESC=门店端 {version}
FAWRS_INTEGRATION_MP_WECHAT_RELEASE_API_BASE=https://fawrs.lanaoboxiang.com
FAWRS_INTEGRATION_MP_WECHAT_AUTO_RELEASE=false
```

注意：

- `RELEASE_API_BASE` 只填协议和域名，不带 `/prod-api`、`/store-api` 或末尾 `/`。员工端会自行拼接 `/store-api/...`。
- `TEMPLATE_ID` 可以在模板尚未准备好时暂时留空，但此时真实通道的“提交草稿”会明确报 501，不会伪造成功。
- `AUTO_RELEASE=false` 表示审核通过后由平台管理员人工点“发布”；上线初期建议保持 `false`。
- `MP_WECHAT_MP_APP_ID/MP_APP_SECRET/OAUTH_REDIRECT_URI` 是可选的**微信公众号服务号**配置，不是第三方 Component 配置，也不是员工小程序配置。不用公众号通知和公众号 OAuth 时可留空。

### 4.3 平台 SaaS 充值支付（可选）

只有需要在后台在线购买套餐/充值时才配置：

```dotenv
FAWRS_INTEGRATION_PAY_PROVIDER=wechat
FAWRS_INTEGRATION_PAY_WECHAT_MCH_ID=<平台商户号>
FAWRS_INTEGRATION_PAY_WECHAT_APP_ID=<平台公众号或小程序AppID>
FAWRS_INTEGRATION_PAY_WECHAT_API_V3_KEY=<平台APIv3密钥>
FAWRS_INTEGRATION_PAY_WECHAT_MERCHANT_SERIAL_NO=<平台商户证书序列号>
FAWRS_INTEGRATION_PAY_WECHAT_PRIVATE_KEY=/opt/fawrs/cert/platform-apiclient_key.pem
FAWRS_INTEGRATION_PAY_WECHAT_NOTIFY_URL=https://fawrs.lanaoboxiang.com/fawrs/pay/notify
# 回调验签：新版微信支付公钥（推荐）
FAWRS_INTEGRATION_PAY_WECHAT_PLATFORM_PUBLIC_KEY=/opt/fawrs/cert/platform-wxpay-public-key.pem
FAWRS_INTEGRATION_PAY_WECHAT_PLATFORM_PUBLIC_KEY_ID=<PUB_KEY_ID_开头的公钥ID>
```

如果商户仍使用旧版平台证书，则不配置上述两个 `PLATFORM_PUBLIC_KEY*`，改为：

```dotenv
FAWRS_INTEGRATION_PAY_WECHAT_PLATFORM_CERT=/opt/fawrs/cert/platform-wxpay-cert.pem
```

`APP_ID` 可以是平台公司已认证的公众号或小程序，但必须已与平台商户号绑定；不能填第三方平台 Component AppID、测试号或未绑定的租户 AppID。Native 扫码支付不需要 AppSecret。

如果暂不开放在线充值，设为 `FAWRS_INTEGRATION_PAY_PROVIDER=disabled`，不要使用会产生“模拟支付成功”的配置。它与企业顾客红包/转账完全无关。

上线验收：重启后确认配置中心支付通道为 `wechat`，用小额测试档位生成二维码并真实支付；确认管理端自动变为“已支付”、计费流水和件数余额增加，再在微信支付商户平台核对交易与回调。回调异常时可主动点“刷新支付状态”走查单补单；同一支付单重复通知不会重复加件数。

### 4.4 修改后重启

```bash
chmod 600 /opt/fawrs/.env
systemctl restart fawrs-server
sleep 10
systemctl is-active fawrs-server
curl -fsS http://127.0.0.1:8081/
journalctl -u fawrs-server --since "10 min ago" --no-pager | tail -160
```

如果服务启动失败，先检查是否误删数据库、Redis、JWT 或 `FAWRS_INTEGRATION_QRCODE_SECRET_KEY` 相关配置，不要反复重启或覆盖 `.env`。

## 5. 企业微信：每个企业单独配置

### 5.1 企微后台先准备

使用企业管理员登录企业微信管理后台，准备：

1. **企业 ID（corpid）**：我的企业 → 企业信息。
2. **自建应用 AgentId 和 Secret**：应用管理 → 自建应用。该应用或客户联系专用应用必须具备客户联系 API 权限。
3. **客户联系权限和接待成员**：客户联系 → 客户/API，确认 `externalcontact/get`、`add_contact_way`、`send_welcome_msg`、`convert_to_openid` 等所需权限，并把相关员工加入可使用范围。
4. **可信域名**：在自建应用网页授权/可信域名相关位置配置 `fawrs.lanaoboxiang.com`，按微信要求完成域名归属校验。
5. **企业可信 IP/IP 白名单**：加入服务器公网出口 IP，而不是 RDS 内网地址。可在服务器执行 `curl -4 https://ifconfig.me` 查询。
6. **回调 Token 和 EncodingAESKey**：在客户联系/事件回调配置中生成并保存；稍后填入本系统同一组值。
7. **员工 UserID**：通讯录中每位领奖归属成员的账号，不是姓名、手机号、`external_userid` 或微信 openid。

`openPlatformAppid` 是可选的 UnionID 归属标记，不参与获取企微 token，也不是支付 AppID。不确定时可以先留空；不要想当然地把第三方 Component AppID、商户 AppID 或 corpid 填入。

### 5.2 企业后台填写

使用该企业管理员登录 Admin，进入“企业业务 → 企微凭证”。

页面分为三个页签，每个页签独立保存，互不覆盖。商户材料未填完时也可以先保存基础应用或客户联系配置；出款通道仍会在真实付款前执行完整就绪校验。

**企业微信基础应用**：

| 页面字段 | 填写内容 |
|---|---|
| 企业微信 corpid | 企业 ID |
| 应用 secret | 具备客户联系接口权限的 Secret；保存后留空表示不修改 |
| 微信开放平台 AppID | 可选，仅作 UnionID 归属标记 |
| 自建应用 agentid | 用于 OAuth、欢迎语等链路的应用 AgentId |
| 回调 Token | 与企微后台一致 |
| 回调 EncodingAESKey | 43 位，与企微后台一致 |

保存后点击“检测已保存的 corpid/secret”。这个按钮**只验证 access_token 和 IP 白名单**，不代表客户联系、回调、OpenID 转换或付款权限已开通，也不会转账。

**客户联系与加微意图**：

| 页面字段 | 填写内容 |
|---|---|
| 接待成员 userid | 默认接待成员，多个用英文逗号分隔；页面“客户联系就绪”要求非空 |
| 「联系我」config_id | 可选；留空时系统可按员工/码创建临时联系我渠道 |
| 固定联系我二维码 URL | 可选兜底图；静态二维码本身不能证明顾客已添加指定员工 |

**企业红包与商户证书**：

| 页面字段 | 填写内容 |
|---|---|
| 发放通道 | 选择 `wework` 或 `wx_transfer`；纯联调前不要在生产使用 Mock |
| 微信支付商户号 | 该企业实际出款商户号 |

按所选通道继续填写支付应用、API 密钥、转账或证书材料。页面显示“客户联系：就绪”和“红包发放/转账：字段已就绪”后，仍需用真实小额付款验证微信侧权限、证书、商户配置和余额。

### 5.3 回调登记

在该企业企微后台的事件回调/客户联系回调中填写：

```text
https://fawrs.lanaoboxiang.com/fawrs/qrcode/wework/callback?tenantId=<该企业租户号>
```

保存时企微会发起 GET 验证；后续添加外部联系人等事件走 POST。多个企业必须使用各自 `tenantId`，不能共用一个固定租户号。

若验证失败，依次检查：Nginx `/fawrs/` 是否转发、后端是否运行、Token/AESKey 是否一致、企业租户号是否正确、服务器时间是否准确，以及日志中的验签/解密错误。

### 5.4 员工和活动还要配置

只填写企业级 `contactUserids` 不够，V35 的“当前归属员工校验”使用每个员工自己的企微映射：

1. 进入商家/门店 → 店员管理。
2. 对每位参与领奖归属的员工点“领奖资料”，填写真实企微成员 `userid`；可上传该员工专属联系二维码作为动态接口失败时的兜底。
3. 店长账号使用的默认归属员工，点“设领奖默认”。它与“设业绩默认”相互独立。
4. 店员本人上报固定归属本人；店长/商家代报时检查本次选择的归属员工。
5. 活动中的“校验领奖员工”先关闭，完成小范围验证后再开启。开启后：无归属员工、员工未配置 `userid`、顾客未添加该员工、企微接口异常都会阻止进入下一步或出款；仅添加同企业其他员工不能通过。

## 6. 出款通道：旧红包和新转账二选一

同一企业同一时间只选择一种真实通道。存在 `PROCESSING/UNKNOWN` 支付单时，系统会阻止切换 Provider、商户号或转账模式；处理中账单只能按原商户单号查询，不能换通道重发。

当前系统活动最低金额默认按 **100 分（1 元）**控制；新版转账单笔上限页面默认 20000 分，可在 100～199999 分之间调整。微信商户产品实际限额、场景限额和余额优先。若微信侧显示可发 0.3 元，也不能只改商户平台来绕过本系统的 1 元下限，需要单独评估并修改系统校验。

### 6.1 旧版企业微信红包（`wework`）

仅当该企业商户号仍有对应产品权限时选择。需要：

| 字段/材料 | 说明 |
|---|---|
| corpid、corpSecret | 同时用于企微身份和接口调用 |
| 支付应用 agentid | 企业微信支付应用 AgentId |
| 支付应用 secret | 企业微信支付应用 Secret，与客户联系应用 Secret 可能不同 |
| 商户号 `mchId` | 已开通企业红包/企业支付并与企微关联 |
| APIv2 密钥 | 微信支付商户平台设置的 APIv2 密钥，不是 APIv3 密钥 |
| PKCS12 证书 | `apiclient_cert.p12` 或 `.pfx`，通过页面上传并加密入库 |
| 证书密码 | 申请/导出证书时设置的密码，常见为商户号，以实际为准 |

操作顺序：

1. 在“企微凭证 → 企业红包与商户证书”选择“旧版企业微信红包”。
2. 填写支付应用、商户号和 APIv2 密钥并独立保存；corpid、应用 secret 在“企业微信基础应用”页维护。
3. 选择 `.p12/.pfx`，输入证书密码，点“校验并上传证书”。
4. 确认页面“红包发放：就绪”。
5. 确保商户号余额充足，并用真实最小金额完成一笔验收。

旧红包走企微红包发送/查询接口，不使用新版商家转账回调。

### 6.2 新版商家转账（`wx_transfer`）

需要先在微信支付商户平台开通“商家转账”，取得转账场景 ID，并把收款 AppID 与商户号绑定。准备：

| 字段/材料 | 说明 |
|---|---|
| corpid、corpSecret | 用于企微身份、外部联系人和 `convert_to_openid` |
| 商户号 `mchId` | 已开通商家转账 |
| 收款 AppID `transferAppid` | 转换得到的 openid 所属小程序/公众号 AppID，须与商户号有合法绑定关系；不是 Component AppID，也不是 corpid |
| 转账场景 ID | 商户平台审核通过的场景 ID |
| 场景报备 JSON | 仅在该场景要求时填写，字段和值必须按商户平台场景要求，例如 `[{"info_type":"活动名称","info_content":"扫码领奖"}]` |
| APIv3 密钥 | 32 位 APIv3 密钥，用于回调解密等 |
| 商户 API 私钥 | `apiclient_key.pem` 的完整 PEM 原文，含真实换行；不要填成单行 `\n` 字符串 |
| 商户证书序列号 | 与该商户 API 私钥/证书对应 |
| 微信支付公钥 ID | 回调验签使用的微信支付公钥 ID；若使用平台证书，则填对应平台证书序列号并保证 PEM 与 ID 匹配 |
| 微信支付公钥/平台证书 PEM | 用于验证微信支付回调签名；不要把商户私钥贴到这里 |
| 转账模式 | `confirm` 逐笔确认，或 `auto` 首次授权后免确认 |

首次切换到 `wx_transfer` 时，保存接口会检查必填项；第一次没有已存密钥可复用，因此应一次性备齐并填写完整。之后 Secret/私钥/PEM 留空表示保持原值。

两种模式：

- **逐笔确认收款**：转账单进入待顾客确认时，H5 使用 `WeixinJSBridge.invoke('requestMerchantTransfer', ...)` 拉起确认。必须在真实微信中测试；普通浏览器无法验证，企业微信内置浏览器是否支持该 JSBridge 也要实测，必要时引导顾客用微信打开。
- **首次授权后免确认**：顾客首次仍需完成授权；同一顾客、商户号、AppID 和场景的有效授权才能复用。授权处理中、失败或未知时不能当成已授权，也不能自动换通道。

转账回调由请求中的 `notify_url` 指向：

```text
https://fawrs.lanaoboxiang.com/fawrs/qrcode/wx-transfer/callback/<企业租户号>
```

如果商户平台的产品设置另有“回调地址/授权域名/可信域名”要求，按同一域名和商户平台提示配置。回调验签、APIv3 解密、商户号/AppID/金额核对和幂等由系统处理。

## 7. 平台型第三方小程序代发

### 7.1 不要混用两个开放平台应用

- 已审核通过的**平台型**第三方应用：使用它的 Component AppID/AppSecret/Token/AESKey。
- 此前的**定制化型**应用：不能完成本系统的平台型扫码授权、component ticket、模板库和代发布流程。
- “审核通过”不等于“已全网发布”。在第三方平台详情中确认当前阶段；未全网发布前，只能为开放平台后台登记的测试授权小程序代发。

### 7.2 开放平台开发配置

权限集编辑已迁移至[微信开发者平台](https://developers.weixin.qq.com/platform/)：扫码登录后进入“我的业务 → 第三方平台 → 权限集 → 管理权限集”，选择平台型应用 `wx139f6b6d7b98c814` 并编辑。代发最小必选为 **ID 18「小程序开发与数据分析」**；若还需代维护名称、头像、简介或类目，再按需选择 ID 30「小程序基本信息管理」。ID 18 是互斥权限集，授权后小程序代码上传、提审和发布由第三方平台代管，商家不能再按原方式直接在公众平台发版。权限集编辑后立即生效，无需全网发布；但已授权企业必须重新扫码更新授权。若名下第三方平台数量为 0，说明当前账号不是该平台管理员或开发者，需由管理员在“微信开发者平台 → 右上角头像 → 账号管理 → 第三方平台”添加开发者，或在旧开放平台“管理中心 → 第三方平台 → 基础设置 → 管理员设置”核对管理员身份。

权限集保存后，再回到第三方平台的“开发资料/开发配置”继续配置；若旧页面按钮仍为灰色，刷新页面或重新登录后再试：

1. 授权事件 URL：`https://fawrs.lanaoboxiang.com/fawrs/wechatopen/notify`。
2. 消息与事件 URL：`https://fawrs.lanaoboxiang.com/fawrs/wechatopen/notify/$APPID$`，保留 `$APPID$`。
3. 授权发起页域名：`fawrs.lanaoboxiang.com`；授权回跳为第 3 节的 `/fawrs/wechatopen/landing`。
4. 服务器出口 IP 白名单。
5. 权限集至少包含小程序开发管理、代码管理；提交全网发布后新增权限需要重新授权。
6. 全网发布前，在“授权测试公众号/小程序”列表登记明天要部署的企业小程序。

开发资料修改后，全网发布前只对“授权测试公众号/小程序列表”中的账号生效；全网发布后才对所有授权账号生效。已授权企业新增权限集后，需要由小程序管理员重新授权或更新授权。

保存授权事件 URL 后，微信会立即或周期性推送 `component_verify_ticket`，之后约每 10 分钟推送一次。若一直没有，检查 URL 验签、Token/AESKey、Nginx 和后端日志；ticket 丢失后只能等下一轮。

### 7.3 制作代码模板

模板 ID 不是 Component AppID，也不是某个企业小程序的 AppID。获取流程：

1. 构建员工端：`cd app && npm run build:mp-weixin`。
2. 用与第三方平台绑定的开发小程序，在微信开发者工具中导入 `app/dist/build/mp-weixin` 并上传。
3. 在第三方平台后台进入草稿箱，把刚上传的代码添加到模板库。
4. 复制模板库中的 `template_id`，填入平台 `.env` 并重启。
5. 在平台“小程序代发 → 模板库”核对草稿和模板。

### 7.4 给每个企业授权和发布

平台管理员进入“平台运营 → 小程序代发”，选择企业：

1. **品牌配置**：填写小程序品牌名称、Logo、主题色。
2. **授权托管**：生成预授权链接，发给该企业小程序管理员；管理员用微信扫码并确认授权。回跳成功后页面显示授权方小程序 AppID，系统保存 authorizer token。
3. **预览 ext.json**：确认包含该企业 `tenantId`、品牌信息和正确的 `apiBase=https://fawrs.lanaoboxiang.com`。
4. **提交草稿**：使用平台模板和该企业 ext.json 上传到授权小程序。
5. **体验码**：让体验成员扫码，验证登录、门店/员工选择、扫码报销售、销售记录。
6. **提交审核**：确认小程序类目、隐私指引、页面内容和测试账号符合微信审核要求。
7. **审核状态/发布**：审核通过后人工发布；驳回时查看微信原因并修改后重新提审。

并不是“任何企业自动都能使用”：必须由平台选择企业、生成预授权链接，并由该企业小程序管理员明确授权。

### 7.5 小程序后台域名和隐私

每个授权小程序都要确保：

- request 合法域：`https://fawrs.lanaoboxiang.com`。
- uploadFile 合法域：如使用 OCR 图片上传，也配置 `https://fawrs.lanaoboxiang.com`。
- 如页面需要加载/下载 OSS 或 CDN 图片，按微信要求补充 downloadFile 域名或业务域名。
- 配置用户隐私保护指引、摄像头/相册等权限说明；第三方模板提交审核前也要同步隐私设置。
- 小程序名称、头像、类目、备案和认证状态满足微信当前审核要求。

开发者工具里勾选“不校验合法域名”只适用于本地开发，不能代替真机和线上域名配置。

## 8. 测试账号与真实资金测试的边界

| 类型 | 能做什么 | 不能做什么 |
|---|---|---|
| 系统平台/企业/门店/员工账号 | 登录 Admin、H5 或员工端，验证权限和业务 | 不等同于企微成员或微信用户身份 |
| 微信开发者工具测试号 | 本地页面、扫码 API 模拟和基本交互 | 不能替代已注册小程序完成第三方授权、模板上传、提审和发布 |
| 第三方平台测试授权小程序 | 全网发布前验证真实授权、草稿、体验码 | 仅限开放平台登记的测试列表，数量和规则以微信后台为准 |
| 企业微信测试企业/测试成员 | 可验证部分通讯录、回调和页面配置 | 客户联系、外部联系人、OpenID 转换和付款权限通常需真实认证企业；以企微后台实际权限为准 |
| 微信支付测试 | APIv3 没有可替代真实商户权限的公开沙箱 | 不能用 Mock 结果认定资金链路通过 |

生产环境保持 `FAWRS_INTEGRATION_WECHAT_MOCK_ALLOWED=false`。租户页面即使选择 Mock，也不能据此完成真实加微、转账或回调。若需演示 Mock，只能在独立测试环境开启，并使用演示数据。

真实付款验收必须获得明确许可，使用商户允许的最小金额执行一笔，核对：商户单号、金额、收款 openid、支付状态、回调/查单、码状态、奖项库存和预算。处理中或结果未知时不得换单重发。

## 9. 明天可直接照做的顺序

1. 确认本次上线是否真的需要现金红包；不需要则先关闭现金活动，只启用报销售主链路。
2. 备份数据库并确认 RDS 快照；不要清理或重置 `baotuxiong` 的商品、溯源码、领取和支付数据。
3. 检查 `/opt/fawrs/.env` 存在且未被覆盖，`FAWRS_INTEGRATION_QRCODE_SECRET_KEY` 保持原值。
4. 配置平台第三方 Component 参数和 `CLAIM_BASE_URL`，重启并确认服务健康、ticket 已收到。
5. 配置企微可信域名、IP 白名单、回调和客户联系权限。
6. 在企业后台填写企微基础配置，确认“客户联系就绪”。
7. 配置员工 `userid`、门店领奖默认和活动归属开关。
8. 若开通出款，只选择一种通道，备齐材料，确认“红包发放/转账就绪”，再做最小金额真实付款。
9. 在第三方平台登记测试小程序，完成授权、ext.json、体验码和真机报销售。
10. 用一枚测试溯源码走完整流程：生成/打印 → 上报前扫码 → 员工报销售 → 顾客扫码/加指定员工 → 领奖页 → 支付/确认 → 后台记录。
11. 验证异常：未上报、已领奖、已退货、未添加指定员工、员工未映射、回调重复、支付处理中。
12. Admin 强制刷新；员工 H5 重新登录；小程序以体验版真机结果为准。

## 10. 常见问题定位

| 现象 | 优先检查 |
|---|---|
| `40164` 或 access_token 获取失败 | 服务器出口 IP 白名单、corpid/secret、Secret 对应应用 |
| 基础连接成功但不能加微/查员工关系 | 客户联系权限、应用可见范围、接待成员、`externalcontact/get` 权限；基础检测不覆盖这些 |
| 企微回调保存失败 | URL 中 `tenantId`、Token/AESKey、Nginx `/fawrs/`、后端时间和日志 |
| OAuth 回跳域名错误 | 企微可信域名、`CLAIM_BASE_URL` 是否为当前 HTTPS 域名、域名归属校验 |
| 顾客添加了其他员工仍被拦截 | V35 要求添加本次码的归属员工；检查码详情归属、员工 `userid` 和门店默认 |
| `convert_to_openid` 失败或 openid/AppID 不匹配 | 外部联系人类型、企微权限、商户 AppID 绑定、`transferAppid` 是否与 openid 所属 AppID 一致 |
| 转账保存时提示配置不完整 | 首次切换需一次性填齐 APIv3、私钥、序列号、公钥 ID/公钥、场景和 AppID |
| 转账处理中不允许换商户号/通道 | 存在处理中或未知支付单；先按原单查询并等待终态 |
| 第三方平台收不到 ticket | 授权事件 URL、Token/AESKey、加密 XML 应答、IP 白名单；等待下一轮 10 分钟推送 |
| 预授权回跳失败 | 授权发起页域名、`AUTH_REDIRECT_URI`、`tenantId`、auth_code 一次性和有效期 |
| 提交草稿报 `templateId 未配置` | 先上传模板到模板库，再配置 `.env` 并重启；这是预期保护 |
| 体验版无法请求接口 | ext.json 的 `apiBase`、小程序 request 合法域、HTTPS 证书、Nginx `/store-api/` |
| 页面显示 Mock 或模拟失败 | 生产 `WECHAT_MOCK_ALLOWED=false` 时禁止 Mock；改为真实 Provider 和凭证，不要通过改数据库伪造成功 |

更底层的接口契约见 `docs/WECHAT-COM-MAPPING.md`，通用凭证申请说明见 `docs/CREDENTIALS.md`，验收清单见 `docs/GO-LIVE-CHECKLIST.md`。
