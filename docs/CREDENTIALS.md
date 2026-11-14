# 联调清单（凭证类）

> M7.1。五通道逐页：申请入口 / 主体资质 / 配置键清单 / 回调 URL 登记项 / 常见坑。
> 配置键 = `deploy/.env.example` 中的环境变量（Spring 宽松绑定直写 application.yml 属性）；全部留空时通道必须报 501，配 mock 时全流程可跑。
> 切换后验证：`python3 deploy/channel-check.py`（逐项 OK/501/SKIP/FAIL + 原因）。

## 1. 微信支付（Native 扫码充值，APIv3）

- **申请入口**：<https://pay.weixin.qq.com> 微信支付商户平台（与公众号/小程序同一主体）。
- **主体资质**：企业营业执照 + 对公账户 + 法人身份证；个体工商户亦可。费率按行业约 0.6%。
- **需要领取的材料**：
  - 商户号 mchId（账户中心 → 商户信息）
  - 公众号/小程序 appId（产品中心 → AppID 账号管理绑定）
  - APIv3 密钥（账户中心 → API 安全 → APIv3 密钥，自行设置 32 位）
  - 商户 API 证书私钥 `apiclient_key.pem` + 证书序列号（账户中心 → API 安全 → 申请 API 证书）
- **配置键**（`fawrs.integration.pay.*`）：
  - `FAWRS_INTEGRATION_PAY_PROVIDER=wechat`
  - `FAWRS_INTEGRATION_PAY_WECHAT_MCH_ID` / `_APP_ID` / `_API_V3_KEY` / `_MERCHANT_SERIAL_NO`
  - `FAWRS_INTEGRATION_PAY_WECHAT_PRIVATE_KEY`（私钥 PEM 内容或文件路径）
  - `FAWRS_INTEGRATION_PAY_WECHAT_PLATFORM_CERT`（平台证书 PEM 内容或文件路径，回调验签用）
  - `FAWRS_INTEGRATION_PAY_WECHAT_NOTIFY_URL=https://<域名>/fawrs/pay/notify`
- **回调登记**：无需在商户平台登记（下单时逐单传 notify_url）；但要求**公网可达 + HTTPS**。
- **常见坑**：
  - APIv3 密钥 ≠ API 密钥（v2）；回调资源 AES-GCM 解密用的是 **APIv3 密钥**。
  - 平台证书会轮换：验签失败优先用 `GET /v3/certificates` 重新拉取（channel-check 的支付项即调此接口验证凭证）。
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

- **申请入口**：<https://open.weixin.qq.com> 开放平台 → 管理中心 → 第三方平台（**全网发布前为测试状态**）。
- **主体资质**：企业 + 开放平台开发者资质认证（300 元/年）；创建「平台型」第三方平台。
- **需要领取的材料**：componentAppId + componentAppSecret；创建时自填的 **消息校验 Token（componentToken）** 与 **加解密 EncodingAESKey（componentAesKey，43 位）**。
- **配置键**（`fawrs.integration.mp.wechat.*`）：
  - `FAWRS_INTEGRATION_MP_PROVIDER=wechat`
  - `FAWRS_INTEGRATION_MP_WECHAT_COMPONENT_APP_ID` / `_COMPONENT_APP_SECRET` / `_COMPONENT_TOKEN` / `_COMPONENT_AES_KEY`
  - `FAWRS_INTEGRATION_MP_WECHAT_AUTH_REDIRECT_URI=https://<域名>/fawrs/wechatopen/landing`
  - `FAWRS_INTEGRATION_MP_WECHAT_API_BASE`（**仅联调/演练**：指向本地 Mock 微信 API 端点；生产留空）
  - `FAWRS_INTEGRATION_MP_WECHAT_TEMPLATE_ID`（M12 代发真实链路：模板库模板 ID；未配则代发流水线 Mock 降级）
  - `FAWRS_INTEGRATION_MP_WECHAT_TEMPLATE_DESC`（可选，版本描述，{version} 占位）
  - `FAWRS_INTEGRATION_MP_WECHAT_RELEASE_API_BASE=https://<API 域名>`（ext.json 注入小程序的服务端地址）
  - `FAWRS_INTEGRATION_MP_WECHAT_AUTO_RELEASE=false`（可选，true=审核通过事件驱动自动发布）
- **模板 ID 取得（人工步，微信限制）**：`cd app && pnpm build:mp-weixin` → 微信开发者工具导入 `app/dist/build/mp-weixin`（appid 用任一测试小程序）→ 用**第三方平台绑定的开发小程序**上传 → 第三方平台后台「草稿箱 → 添加到模板库」→ 列表中的 `template_id` 配入上键。
- **回调登记**（第三方平台详情 → 开发配置）：
  - **授权事件 URL**：`https://<域名>/fawrs/wechatopen/notify`（收 component_verify_ticket + 授权/取消授权事件；保存时微信立即推 ticket，必须已能正确验签应答 success）
  - **消息与事件 URL**：同上（本系统只做小程序代发，可不单独配）
  - 授权发起页域名 / 授权测试公众号/小程序列表（测试阶段必须登记授权方）
  - 白名单 IP：component_access_token 获取需要
- **权限集**：小程序 → 开发管理 + 代码管理（代发必须）；提交全网发布后权限集变更需重新授权。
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

> 契约详见 `docs/WECHAT-COM-MAPPING.md`（四接口映射 + 待真实账号确认清单）。
> 与平台级凭证的区别：**这是租户（企业）自己的微信生态**，红包资金由企业出、私域客户资产归企业。

- **申请入口**：<https://work.weixin.qq.com> 企业微信管理后台（客户联系权限）+ 企业支付商户号（企微绑定的微信支付商户号）。
- **需要领取的材料**：企业 corpid、客户联系/应用 secret、企业支付商户号 mch_id、APIv3 密钥、「联系我」活码 config_id 与二维码。
- **配置入口**（不落 yml，AES 入库 `tenant_wework_config`）：企业后台「企业业务 → 企微凭证」（perms `fawrs:wework:config`，子账号不可见）。
  - `provider=mock`（默认/留空）= 模拟加企微回调 + 模拟发放（开发/演示全程无真实资金）。
  - `provider=wework` = 四要素（corpid/secret/mch_id/APIv3）齐全判定 ready；契约先行，未接入前降级 Mock 并告警。
- **回调登记**（真实接入时）：企微管理后台 → 客户联系「联系我」→ 回调 URL `https://<企业H5域名>/fawrs/qrcode/wework/callback`（**待实现**，Token/EncodingAESKey 届时补配置列）。
- **通道核查**：`GET /fawrs/platform/integration/check?tenantId=<企业租户>` 追加 `tenant-wework[<租户>]` 检查项（mock=OK 降级说明 / 四要素不全=501 缺项 / 齐全=OK 契约先行）。
- **上线清单**：`docs/GO-LIVE-CHECKLIST.md` 增加租户级验收——每开通一个企业租户：配企微凭证 → 通道核查 → 小额实发一单 → 对账 claim_log。
