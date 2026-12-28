# 联调清单（凭证类）

> M7.1。五通道逐页：申请入口 / 主体资质 / 配置键清单 / 回调 URL 登记项 / 常见坑。
> 配置键 = `deploy/.env.example` 中的环境变量（Spring 宽松绑定直写 application.yml 属性）；全部留空时通道必须报 501，配 mock 时全流程可跑。
> 切换后验证：`python3 deploy/channel-check.py`（逐项 OK/501/SKIP/FAIL + 原因）。

## 1. 微信支付（Native 扫码充值，APIv3）

- **申请入口**：<https://pay.weixin.qq.com> 微信支付商户平台（与公众号/小程序同一主体）。
- **主体资质**：企业营业执照 + 对公账户 + 法人身份证；个体工商户亦可。费率按行业约 0.6%。
- **需要领取的材料**：
  - 商户号 mchId（账户中心 → 商户信息）
  - 公众号/小程序 appId（产品中心 → AppID 账号管理绑定；必须与当前商户号存在绑定关系）
  - APIv3 密钥（账户中心 → API 安全 → APIv3 密钥，自行设置 32 位）
  - 商户 API 证书私钥 `apiclient_key.pem` + 证书序列号（账户中心 → API 安全 → 申请 API 证书）
- **配置键**（`fawrs.integration.pay.*`）：
  - `FAWRS_INTEGRATION_PAY_PROVIDER=wechat`
  - `FAWRS_INTEGRATION_PAY_WECHAT_MCH_ID` / `_APP_ID` / `_API_V3_KEY` / `_MERCHANT_SERIAL_NO`
  - `FAWRS_INTEGRATION_PAY_WECHAT_PRIVATE_KEY`（私钥 PEM 内容或文件路径）
  - 回调验签二选一：`FAWRS_INTEGRATION_PAY_WECHAT_PLATFORM_PUBLIC_KEY` + `_PUBLIC_KEY_ID`（新版微信支付公钥，推荐），或 `FAWRS_INTEGRATION_PAY_WECHAT_PLATFORM_CERT`（旧版平台证书）
  - `FAWRS_INTEGRATION_PAY_WECHAT_NOTIFY_URL=https://<域名>/fawrs/pay/notify`
- **回调登记**：无需在商户平台登记（下单时逐单传 notify_url）；但要求**公网可达 + HTTPS**。
- **常见坑**：
  - APIv3 密钥 ≠ API 密钥（v2）；回调资源 AES-GCM 解密用的是 **APIv3 密钥**。
  - 平台证书会轮换：验签失败优先用 `GET /v3/certificates` 重新拉取（channel-check 的支付项即调此接口验证凭证）。
  - 新版微信支付公钥模式不需要下载平台证书；公钥 ID 必须与回调头 `Wechatpay-Serial` 一致，公钥文件使用 `BEGIN PUBLIC KEY` 格式。
  - 回调会校验时间戳（前后 5 分钟）、AppID、商户号、金额和商户订单号；切换商户号或 AppID 后必须同步修改全部配置。
  - 私钥内容含换行：写 .env 时用文件路径更稳（`FAWRS_INTEGRATION_PAY_WECHAT_PRIVATE_KEY=/opt/fawrs/cert/apiclient_key.pem`）。
  - 沙箱：微信支付 v3 无公开沙箱，联调用 0.01 元真实下单后原路退款。

## 2. 公众号（模板消息 + 网页授权收 openid）

- **申请入口**：<https://mp.weixin.qq.com> 注册**服务号**（订阅号无模板消息权限）。
- **主体资质**：企业；服务号需微信认证（300 元/年）。
- **需要领取的材料**：appId + appSecret（设置与开发 → 基本配置）；IP 白名单登记服务器出口 IP。
- **模板消息**：功能 → 模板消息 → 选行业后从模板库挑模板，得到 template_id（对应平台配置 `notify.mp.tplid.{scene}`）。
- **配置键**（`fawrs.integration.mp.wechat.*`）：
  - `FAWRS_INTEGRATION_MP_PROVIDER=wechat`
  - `FAWRS_INTEGRATION_MP_WECHAT_MP_APP_ID` / `_MP_APP_SECRET`
  - `FAWRS_INTEGRATION_MP_WECHAT_OAUTH_REDIRECT_URI=https://<域名>/fawrs/mp/oauth/callback`
- **回调/域名登记**：
  - 网页授权域名：设置与开发 → 公众号设置 → 功能设置 → **网页授权域名**填 `<域名>`（不带协议；openid 收集链路 `/fawrs/mp/oauth/callback` 挂此域名）。
  - 服务器 IP 白名单：基本配置 → IP 白名单（取 access_token 必须）。
- **常见坑**：
  - errcode 40164 = 服务器 IP 不在白名单。
  - snsapi_base 不需要用户点头，但**必须已关注公众号**才有 openid；未关注时 code 换 openid 失败。
  - access_token 每日 2000 次上限：服务端已 Redis 缓存（提前 5 分钟过期），不要绕开缓存直连。
  - openid 与公众号一一对应：换主体/换号后 tenant_notify 的 openid 全部失效需重绑。

## 3. 阿里云短信

- **申请入口**：<https://dysms.console.aliyun.com> 短信服务。
- **主体资质**：企业实名认证；签名需与营业执照/商标/App 关联审核（约 2 小时-2 天）。
- **需要领取的材料**：AccessKey ID/Secret（RAM 子账号，仅授 AliyunDysmsFullAccess）；审核通过的**签名**与**模板 CODE**。
- **模板**：国内短信 → 模板管理 → 添加模板（验证码/通知类）；模板参数 `${balance}` 等对应平台配置 `notify.sms.tplcode.{scene}`。
- **配置键**（`fawrs.integration.sms.*`）：
  - `FAWRS_INTEGRATION_SMS_PROVIDER=aliyun`
  - `FAWRS_INTEGRATION_SMS_ALIYUN_ACCESS_KEY_ID` / `_ACCESS_KEY_SECRET` / `_SIGN_NAME`
- **回调登记**：无（本系统不接收回执）。
- **常见坑**：
  - `isv.SMS_SIGNATURE_ILLEGAL` = 签名未过审或与 AccessKey 所属账号不一致。
  - 签名走 ACS-HMAC-SHA1（代码已实现），**AccessKeySecret 尾部要拼 `&`** 再 HMAC（已实现，勿改）。
  - 触发流控 `isv.BUSINESS_LIMIT_CONTROL`：模板默认单号 50 条/天，检查脚本连刷会被限。
  - 欠费短信即停机：短信账户余额与主账户分开，注意续费。

## 4. 百度 OCR（吊牌识别）

- **申请入口**：<https://ai.baidu.com> 智能云 → 文字识别。
- **主体资质**：个人/企业均可，免费额度通用文字识别 1000 次/月（QPS 2）。
- **需要领取的材料**：创建应用得到 API Key + Secret Key（aip.baidubce.com/oauth/2.0/token 换 access_token，30 天有效，服务端内存缓存 25 天）。
- **配置键**（`fawrs.integration.ocr.*`）：
  - `FAWRS_INTEGRATION_OCR_PROVIDER=baidu`
  - `FAWRS_INTEGRATION_OCR_BAIDU_API_KEY` / `_SECRET_KEY`
- **回调登记**：无（纯服务端调用）。
- **常见坑**：
  - `error=invalid_client` = Key 对错误或未开通文字识别服务（创建应用后要勾选）。
  - 免费 QPS 2：门店端连拍会 429（`qps request forbidden`），服务端已按张串行，仍建议引导店员单张拍摄。
  - access_token 30 天有效但**重启即失内存缓存**，首次调用延迟 ~1s 属正常。

## 5. 微信第三方平台（代发小程序）

- **账号类型必须选「平台型」**：平台型支持商家扫码授权、`component_verify_ticket`、模板库、代码上传、提审和发布；「定制化型」只生成 `serviceProviderTicket` 用于标记小程序由该开发者开发，**不适用本节的 Component AppID、授权事件 URL 和代发接口**。若已误建定制化型，需在开放平台确认能否转换类型，或另行创建平台型账号。
- **申请入口**：<https://open.weixin.qq.com> 开放平台 → 管理中心 → 第三方平台（**全网发布前为测试状态**）。
- **主体资质**：企业 + 开放平台开发者资质认证（300 元/年）；创建时选择「平台型」。
- **需要领取的材料**：componentAppId + componentAppSecret；创建时自填的 **消息校验 Token（componentToken）** 与 **加解密 EncodingAESKey（componentAesKey，43 位）**。
- **配置键**（`fawrs.integration.mp.wechat.*`）：
  - `FAWRS_INTEGRATION_MP_PROVIDER=wechat`
  - `FAWRS_INTEGRATION_MP_WECHAT_COMPONENT_APP_ID` / `_COMPONENT_APP_SECRET` / `_COMPONENT_TOKEN` / `_COMPONENT_AES_KEY`
  - `FAWRS_INTEGRATION_MP_WECHAT_AUTH_REDIRECT_URI=https://<域名>/fawrs/wechatopen/landing`
  - `FAWRS_INTEGRATION_MP_WECHAT_API_BASE`（**仅联调/演练**：指向本地 Mock 微信 API 端点；生产留空）
  - `FAWRS_INTEGRATION_MP_WECHAT_TEMPLATE_ID`（M12 代发真实链路：模板库模板 ID；`provider=wechat` 时未配会直接报 501，不生成 `MOCK-DRAFT-*` / `MOCK-AUDIT-*`）
  - `FAWRS_INTEGRATION_MP_WECHAT_TEMPLATE_DESC`（可选，版本描述，{version} 占位）
  - `FAWRS_INTEGRATION_MP_WECHAT_RELEASE_API_BASE=https://<API 域名>`（ext.json 注入小程序的服务端地址）
  - `FAWRS_INTEGRATION_MP_WECHAT_AUTO_RELEASE=false`（可选，true=审核通过事件驱动自动发布）
- **模板 ID 取得（人工步，微信限制）**：`cd app && pnpm build:mp-weixin` → 微信开发者工具导入 `app/dist/build/mp-weixin`（appid 用任一测试小程序）→ 用**第三方平台绑定的开发小程序**上传 → 第三方平台后台「草稿箱 → 添加到模板库」→ 列表中的 `template_id` 配入上键。
- **回调登记**（第三方平台详情 → 开发配置）：
  - **授权事件 URL**：`https://<域名>/fawrs/wechatopen/notify`（收 component_verify_ticket + 授权/取消授权事件；保存时微信立即推 ticket，必须已能正确验签应答 success）
  - **消息与事件 URL**：`https://<域名>/fawrs/wechatopen/notify/$APPID$`（必须保留字面量 `$APPID$`；微信推送时会替换为授权小程序 AppID。审核结果等授权方事件走此地址，后端按路径 AppID 定位租户）
  - `COMPONENT_AES_KEY` 必须是 **43 位 EncodingAESKey**，不是 64 位十六进制字符串；四项 Component 凭证必须属于同一个平台型第三方平台。修改服务器 `.env` 后执行 `systemctl restart fawrs-server`。
  - 授权发起页域名 / 授权测试公众号/小程序列表（测试阶段必须登记授权方）
  - 白名单 IP：component_access_token 获取需要
- **权限集**：[微信开发者平台](https://developers.weixin.qq.com/platform/)扫码登录 → 我的业务 → 第三方平台 → 权限集 → 管理权限集；代发最小必选为 **ID 18「小程序开发与数据分析」**（含代码上传、提审、发布、服务器域名等，属于互斥权限集）。编辑后立即生效、无需全网发布；已授权账号需重新扫码更新授权。若看不到第三方平台，确认当前账号是该平台管理员或开发者。
- **全网发布（上线）**：测试状态只能服务登记的测试号；全网发布需过**自动化检测**——检测项为「授权事件 + 返回 api 文本消息/事件」（后者仅公众号消息权限集需要，本系统只做小程序代发，重点是**正确应答 component_verify_ticket 推送 = 字面量 success**，已实现 `WXBizMsgCrypt` 验签解密）+ 人工审核材料（业务说明、演示视频）。材料清单与检测项对照见 `docs/GO-LIVE-CHECKLIST.md` §5。
- **常见坑**：
  - component_verify_ticket 每 10 分钟推送一次，**丢了只能等下一轮**（服务端 Redis 存 12h，channel-check 第三方平台项可观察是否就绪）。
  - 消息体是**加密 XML**：验签 `msg_signature=SHA1(sort(token,timestamp,nonce,encrypt_msg))`；AES 密钥 = Base64(EncodingAESKey+"=")、IV = 密钥前 16 字节、PKCS7 块长 32、明文含 appId 尾校验——已全部封装在 `WXBizMsgCrypt`（官方测试向量单测守护）。
  - 授权回跳 `redirect_uri` 必须在授权发起页域名下；服务端在回跳里用 `auth_code`（10 分钟一次性）换 authorizer token。
  - authorizer_access_token 2 小时有效：服务端 30 分钟定时巡检刷新（满 90 分钟即刷），refresh_token 长效。
  - 全网发布前最多 5 个测试授权方；发布后不限。

## 附：通道切换验证

```bash
# 1) 凭证留空（真实 provider + 空凭证）→ 每通道应 501 并指明缺哪个键
# 2) mock provider（默认）→ 全绿
python3 deploy/channel-check.py
# 3) 真凭证 → 全绿（短信可加 --phone 实发一条）
python3 deploy/channel-check.py --phone 13800000000
```

演练留档模板见 `docs/GO-LIVE-CHECKLIST.md`。

## 6. 企业微信 / 企业支付（租户级，活码领奖链路）

> 契约详见 `docs/WECHAT-COM-MAPPING.md`。
> 与平台级凭证的区别：平台级微信支付/公众号/短信/OCR/OSS 用于 SaaS 计费、通知、OCR 和文件存储，**不用于顾客红包**；本节材料属于当前企业，红包资金由企业承担，客户资产归企业。

- **申请入口**：<https://work.weixin.qq.com> 企业微信管理后台（客户联系权限）+ 企业支付商户号（企微绑定的微信支付商户号）。
- **客户联系材料**：corpid、自建应用 secret/agentid、回调 Token/EncodingAESKey、接待成员 userid；固定 `config_id` 和二维码 URL 可选。客户联系就绪判断还要求 `provider=wework`。
- **红包材料**：corpid、corpSecret、支付应用 agentid/secret、企业支付商户号 `mch_id`、微信支付 **APIv2 密钥**、商户 PKCS12 证书及证书密码。APIv3 字段仅保留给其他支付能力，不参与本红包接口签名。
- **配置入口**（不落 yml，AES 入库 `tenant_wework_config`）：企业后台「企业业务 → 企微凭证」（perms `fawrs:wework:config`，子账号不可见）。
  - 只有显式 `provider=mock` 且 `FAWRS_INTEGRATION_WECHAT_MOCK_ALLOWED=true` 才模拟加微、欢迎语和发放；`prod` 默认 `false`，此时 Mock 会明确报 501。
  - `provider=wework` 时任一必需项缺失都会显示缺失项并拒绝真实发送，**不会静默降级 Mock**。
  - 「检测已保存的 corpid/secret」只强制刷新并验证 `access_token`，可发现 secret 错误和出口 IP 白名单问题；**不代表**客户联系、`convert_to_openid`、回调、商家转账或付款权限已经开通，也不会发起真实转账。
  - PKCS12 证书和密码只加密存数据库，不写服务器固定证书路径，不提交仓库；替换证书时重新上传 `.p12/.pfx` 并输入密码。
- **回调登记**：企微管理后台 → 客户联系「联系我」→ 回调 URL `https://<域名>/fawrs/qrcode/wework/callback?tenantId=<企业租户号>`；GET 用于 URL 验证，POST 处理 `add_external_contact`。多个企业分别使用带自己 `tenantId` 的 URL。
- **API 域名配置**：生产使用 `https://qyapi.weixin.qq.com` 和 `https://api.mch.weixin.qq.com`；本地桩只允许在测试/演练覆盖 `FAWRS_INTEGRATION_QRCODE_WEWORK_API_BASE`、`FAWRS_INTEGRATION_QRCODE_PAY_API_BASE`。
- **上线清单**：每个企业分别验证“客户联系就绪”和“红包就绪”；先完成加微、state、欢迎语票据和配置缺失提示。真实转账必须取得明确付款许可后，用最小金额执行一笔并核对原商户单号、支付单状态、预算占用和码状态。
- **领奖 H5 基址**：平台环境变量 `FAWRS_INTEGRATION_QRCODE_CLAIM_BASE_URL` 必须为 `https://<域名>/fawrs/qrcode/r`。它用于二维码、OAuth 回跳和欢迎语领取票据；不要填管理端 `/h5/` 或 `/login` 地址。
