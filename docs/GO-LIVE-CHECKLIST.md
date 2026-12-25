# 上线切换演练留档（GO-LIVE CHECKLIST）

> M7.5。五通道从「留空 501 → mock 绿 → 真凭证/真链路绿」三步切换的演练记录。
> 本记录于 2026-10-02 在本机完成（真凭证未到位，真实代码路径以本地 Mock 微信 API 端点 `deploy/mock-wechat-api.py` 验证；真凭证到位后按 §6 复跑即完成最终切换）。

## 1. 演练环境

- 实例 A（mock 全绿）：主开发实例 `http://localhost:8081`（provider 全 mock）
- 实例 B（真实化演练）：OEM 演练实例 `http://localhost:8084`（库 fawrs_oem_drill、redis db=3、`--fawrs.integration.mp.provider=wechat` + 第三方平台四件套（官方测试向量值）+ `--fawrs.integration.mp.wechat.api-base=http://127.0.0.1:8099` 指向本地桩）
- 本地桩：`python3 deploy/mock-wechat-api.py 8099`（第三方平台四接口 + 公众号 token + 网页授权）
- 工具：`deploy/channel-check.py`、`deploy/wx-ticket-push.py`（python 实现 WXBizMsgCrypt 加密推送）

## 2. 三步证据

### 2.1 凭证留空 → 501（指明缺哪个键）✅

`provider=wechat` + 凭证留空启动 8084，`channel-check.py --base http://localhost:8084`（2026-10-02 22:03 实录）：

```
🔶 [ 501] 公众号    provider=wechat   公众号凭证未配置（fawrs.integration.mp.wechat.mpAppId/mpAppSecret），请先在平台配置中心维护
🔶 [ 501] 第三方平台  provider=wechat   component_verify_ticket 未就绪（等待微信推送，约 10 分钟一轮；确认授权事件 URL 已配置且可公网访问）
✅ [  OK] 支付/短信/OCR provider=mock（未切换通道不受影响）
```

- [x] 支付 pay=wechat 空凭证 → 501（mchId/appId/apiV3Key/privateKey/serialNo）— 代码路径同公众号，单测覆盖（IntegrationSwitchTest）
- [x] 短信 aliyun 空凭证 → 501（accessKeyId/accessKeySecret/signName）
- [x] OCR baidu 空凭证 → 501（apiKey/secretKey）— OcrDisabledSwitchTest 覆盖
- [x] 公众号 wechat 空凭证 → 501（mpAppId/mpAppSecret）— 实录见上
- [x] 第三方平台 wechat 空凭证/ticket 未就绪 → 501 — 实录见上

### 2.2 mock 全绿 ✅

`channel-check.py`（2026-10-02 21:57 实录，实例 A）：

```
✅ [OK] 支付 mock   3ms  mock 下单/查单成功（本地模拟，查单状态 unpaid）
✅ [OK] 短信 mock   2ms  mock 发送成功（本地模拟，写日志即成功）
✅ [OK] 公众号 mock  2ms  mock 模板消息成功（本地模拟）
✅ [OK] OCR  mock   5ms  mock 识别成功（本地模拟，固定样张结果）
✅ [OK] 第三方平台 mock  0ms  mock 授权/代发全流程可用（预授权→模拟授权→发布流水线）
共 5 通道：FAIL 0 / 未就绪(501) 0
```

- [x] 退出码 0（FAIL=0）；纳入回归：`IntegrationCheckIntegrationTest`（mock 五通道全 OK + 越权 403）

### 2.3 真链路绿（本地桩验证真实代码路径）✅

`wx-ticket-push.py --base http://localhost:8084`（python 加密 → Java `WXBizMsgCrypt` 验签解密，2026-10-02 22:16 实录）：

```
推送 encrypted component_verify_ticket → http://localhost:8084  应答: success
```

`channel-check.py --base http://localhost:8084`（2026-10-02 22:16 实录）：

```
✅ [OK] 公众号    provider=wechat  163ms  公众号 access_token 获取成功（mpAppId=wxMPSTUBAPPID）
✅ [OK] 第三方平台  provider=wechat   27ms  component_access_token 换取成功（第三方平台凭证 + ticket 有效）
共 5 通道：FAIL 0 / 未就绪(501) 0
```

真实链路全流程（2026-10-02 22:17 实录，实例 B）：

```
3. 预授权链接（真实）：https://mp.weixin.qq.com/safe/bindcomponent?action=bindcomponent&no_scan=1
   &component_appid=wxb11529c136998cb6&pre_auth_code=MOCK-API-PREAUTH-1
   &redirect_uri=.../fawrs/wechatopen/landing%3FtenantId=876527&auth_type=3#wechat_redirect
4. 授权回跳 landing?auth_code=... → <h2>授权成功</h2>
5. 授权方入库（AES 脱敏）：appid=wxMOCKAPIAPP1 accessTokenMasked=MOCK****OKEN funcInfo=[{"funcscope_category":{"id":17}}]
6. openid 绑定链接（真实）：https://open.weixin.qq.com/connect/oauth2/authorize?appid=wxMPSTUBAPPID
   &redirect_uri=.../fawrs/mp/oauth/callback&response_type=code&scope=snsapi_base&state=...#wechat_redirect
7. callback?code=good → <h2>绑定成功</h2> → tenant_notify.notifyOpenid=oMOCKAPI_openid_1
```

- [x] 加密 ticket 推送互通（python 加密 → Java 解密，签名校验通过）
- [x] component_access_token 换取与 Redis 托管
- [x] 真实预授权链接 → auth_code 回跳绑定 → 授权方 token AES 入库
- [x] snsapi_base 授权链接 → code 换 openid → tenant_notify 回写
- [x] 厂商报错原文透传（桩 errcode 40029 → 失败页含 40029；`MpOauthRealIntegrationTest`）
- [x] 凭证错误时打到真实厂商的失败留痕（公众号 stub appid 打真实微信返回 `invalid appid rid:...`，2026-10-02 22:10 实录——佐证开关切真后链路真实出站）

## 3. 第三方平台加解密验收（M7 核心）

- [x] `WXBizMsgCrypt` 过官方测试向量：确定性加密（固定 randomStr）字节级等于官方密文（短/长 XML 两向量）、解密还原、签名不符拒绝、AppId 尾校验、密钥 43 位校验——`WXBizMsgCryptTest` 8 用例全绿
- [x] M5 Mock 回归不破坏：`WechatOpenIntegrationTest` 绿（mock 预授权/授权/代发状态机/越权）
- [x] provider=wechat 时 mock 入口关闭：mock-authorize 报 501、mock-callback 报 501、admin 代发页隐藏「模拟授权/模拟驳回」（`WechatOpenRealIntegrationTest`、`MpOauthRealIntegrationTest`）

## 4. openid 最小链路验收

- [x] 绑定链接生成（批发商 `/fawrs/notify/oauth-url`）→ state 10 分钟一次性
- [x] mock 回跳回写 + 手机号保留（`MpOauthMockIntegrationTest`）
- [x] 真实回跳 code 换 openid 回写（`MpOauthRealIntegrationTest` + 实例 B 实录）
- [x] 回调地址免登录白名单（`/fawrs/mp/oauth/callback`、`/fawrs/mp/oauth/mock-callback`、`/fawrs/wechatopen/landing`）
- [x] 租户隔离安全：openid 回写走 TenantHelper.ignore（匿名回调上下文），state 绑定 tenantId 防串号

## 5. 全网发布（第三方平台上线）材料清单

- [x] 授权事件 URL 正确应答 component_verify_ticket（字面量 success，加解密见 §3）
- [x] 取消授权事件处理（unauthorized → 解绑，`WechatOpenRealIntegrationTest` step 8）
- [ ] 权限集截图（小程序开发管理 + 代码管理）— 待真实平台账号
- [ ] 业务说明文档 + 演示视频（品牌配置→授权→代发全流程）— 待真实平台账号
- [ ] 授权测试号登记（全网发布前最多 5 个）— 待真实平台账号

## 6. 真凭证到位后的最终切换步骤（复跑本清单）

1. 按 `docs/CREDENTIALS.md` 逐通道申请并填入 `/opt/fawrs/.env`（或启动参数），重启实例
2. **微信第三方平台**：先在开放平台登记授权事件 URL → 保存触发真实 ticket 推送 → 观察日志 `[WECHAT-OPEN] component_verify_ticket 已托管`
3. `python3 deploy/channel-check.py [--phone <测试手机号>]` → 五通道全 OK
4. 授权链路：平台代发页选租户 → 生成预授权链接 → 测试号扫码 → 回跳「授权成功」→ 代发一页走通
5. openid 链路：批发商通知页「微信绑定 openid」→ 链接发接收人微信打开 → 回写成功
6. 更新本文件 §2 三步证据为真凭证实录（替换桩证据），标注日期与操作人

## 7. 回归基线

- [x] 全量回归（M7 完成后执行，结果记录在 `docs/PLAN.md` M7 进度段）

## 8. 企微活码领奖链路验收（M11-11.8，按企业执行）

- [ ] 回调 URL 验证：企微后台保存回调配置即触发 GET 验证 → 服务器日志验签+echostr 解密返回成功
- [ ] 加企微事件：测试号添加「联系我」→ 日志收到 add_external_contact → 欢迎语推送成功（引导文案，无诱导词）
- [ ] OAuth 全链：企微 UA 打开码 URL → 落地页直达按钮 → 授权回跳自动绑定（qrcode_wework_bind 有记录）→ 领奖页 → 领取成功翻「已领奖」
- [ ] 重复领取拦截：同码同 external_userid 再领 → 已领奖文案；换号领 → 限领文案
- [ ] 非企微环境：微信 UA 打开 → 「联系我」二维码引导；浏览器打开 → 对应提示文案
- [ ] 通道核查留档：`/fawrs/platform/integration/check?tenantId=X` 客户联系与出款配置均就绪截图；基础 `access_token` 检测通过不等于付款权限已验收

## 9. 小程序代发真实链路验收（M12，每租户/每次发版执行）

### 9.0 前置：租户小程序账号从零准备（一次性，企业侧操作）

> 代开发**不要求小程序已上线**——代发流水线（传代码→体验版→提审→发布）就是把空壳小程序推上线的过程。但账号必须先注册存在。

- [ ] 注册小程序（二选一）：① 企业有已认证公众号 → 公众号后台「小程序管理 → 快速注册并认证小程序」（复用资质，免 300 元，几分钟）；② mp.weixin.qq.com 常规注册（企业主体+营业执照+管理员微信，建议微信认证 300 元/年，本项目门店端无支付故不强制）
- [ ] 第三方平台**全网发布前**：把小程序原始 ID 登记到第三方平台后台「开发配置 → 授权测试小程序列表」（最多 5 个；发布后不限）
- [ ] 小程序后台一次性设置：名称/头像/简介、**服务类目**（提审前置，本平台提审自动读取已设类目）、成员管理添加**体验成员**（体验码仅体验成员可扫开）
- [ ] 通道核查 wechatopen 项显示「代发代码管理就绪（templateId 已配）」
- [ ] `provider=wechat` 但模板 ID 缺失时，提交草稿应直接报 501；审核未通过时禁止 release，真实通道禁止人工注入“审核驳回”
- [ ] 代发页选租户 → 提交草稿 → 微信侧草稿生成（draftId=REAL-版本号；ext.json 预览含 tenantId/品牌/releaseApiBase）
- [ ] 体验码弹窗出码 → 体验成员微信扫码进体验版 → 登录/扫码报销售全通
- [ ] 提交审核 → auditId 为真实数字（非 MOCK- 前缀）；「审核状态」实时查返回微信原文
- [ ] 微信审核通过事件推送 → 发布单停 auditing（autoRelease=false）→ 人工点发布 → released；或 autoRelease=true 自动 released
- [ ] 审核驳回场景：事件推送 → 状态 rejected 透传微信原因 → 修改后重提审核
- [ ] 撤销审核：auditing → undocodeaudit → draft 且 auditId 清空
- [ ] 小程序服务器域名：首次授权后调 modify_domain 代设（或微信后台手配 request 合法域=releaseApiBase 域）

## 10. 测试号真实联调顺序（2026-12-24，商城联动暂停）

> 本轮不接员工分销 ID、商城广告、商城关系核验或 UnionID 商城映射。以下只验证企业微信、平台型第三方小程序、员工报销售和顾客领奖 H5；所有步骤均走真实代码路径，不用 Mock 冒充成功。

### 10.1 平台型第三方平台

- [ ] `/opt/fawrs/.env` 设置 `FAWRS_INTEGRATION_MP_PROVIDER=wechat`，并配置 `COMPONENT_APP_ID/APP_SECRET/TOKEN/AES_KEY`；`API_BASE` 保持为空。
- [ ] 授权事件 URL 为 `https://fawrs.lanaoboxiang.com/fawrs/wechatopen/notify`，消息与事件 URL 为 `https://fawrs.lanaoboxiang.com/fawrs/wechatopen/notify/$APPID$`。
- [ ] 保存配置后收到真实 `component_verify_ticket`；平台通道检查不再提示 ticket 缺失。
- [ ] 将测试小程序加入授权测试列表，完成预授权、授权回跳和 authorizer token 入库。
- [ ] `TEMPLATE_ID` 未配置时，提交草稿必须明确报 501；不得生成 `MOCK-DRAFT-*` 或 `MOCK-AUDIT-*`。
- [ ] 模板就绪后验证体验版：`tenantId/apiBase` 来自 `ext.json`，员工账号登录、扫码报销售、销售单查询可用。

### 10.2 企业微信与顾客 H5

- [ ] 企业后台配置 `provider=wework` 或 `wx_transfer`，保存 corpid/secret/agentid、回调 Token/AESKey、接待成员和实际出款凭证。
- [ ] 在门店员工资料中填写真实企微成员 `userid`；店长账号设置“领奖默认”员工。分别用店员本人、店长、商家代报提交一笔，核对码详情的领奖归属、来源和时间；业绩店员与领奖归属可以不同。
- [ ] 活动关闭“校验领奖员工”时，不新增当前员工关注拦截；开启后，未添加本次归属员工、仅添加企业内其他员工、员工已停用或未映射 `userid` 均应在出款前被拒绝，并记录 `wecom_staff_result`。
- [ ] 对已添加当前员工的老顾客验证直接进入领奖；`externalcontact/get` 返回的 `unionid` 应加密保存并记录 AppID，后台、日志和导出不得出现明文 UnionID/external_userid。
- [ ] 上报后、支付单创建前验证单码/按销售单补录改派及逐码审计；已领奖、支付处理中或已有支付单的码整批拒绝，不存在/跨企业码 ID 不得造成部分更新。
- [ ] 点击“检测已保存的 corpid/secret”只验证 access_token；该结果不代表客户联系、OpenID 转换、回调或付款权限已开通。
- [ ] 回调 URL 按企业区分：`https://fawrs.lanaoboxiang.com/fawrs/qrcode/wework/callback?tenantId=<租户号>`，GET 验证和 `add_external_contact` 事件均留日志。
- [ ] 顾客扫码后按“未上报/已上报/已领取/已退货”显示真实状态；未上报可先加微，但不能出款。
- [ ] 加微欢迎语中的限时领取票据可打开 H5；同一溯源码、同一顾客重复领取被拦截，不同溯源码可分别领取。
- [ ] 已上报且已加微的码进入确认领取页；票据过期、OAuth state 重用、签名错误、跨企业码均拒绝。

### 10.3 资金通道验收边界

- [ ] 生产保持 `FAWRS_INTEGRATION_WECHAT_MOCK_ALLOWED=false`；未配置或无付款权限时，页面和接口返回明确缺失项/微信错误，不显示“模拟发放成功”。
- [ ] 旧企微红包与新版商家转账分别验证；测试号未开通产品时只记录预期失败，不通过改状态伪造成功。
- [ ] 真实付款验收必须另行取得明确操作许可，使用商户允许的最小金额执行一笔，并核对商户单号、金额、收款 openid、回调/查单、支付单和码状态。
- [ ] 回调验签、解密、金额与 AppID 校验、幂等和乱序事件通过后，才能认定资金链路具备上线条件。

本轮自动化验证覆盖本地微信 API 桩、签名/解密、状态机和异常分支；它不等同于真实企业微信、真实小程序或真实商户号联调通过。

V35 不包含商城 `mch_id`、共享商城数据源、分销关系写入/严格模式或待绑定补绑；活动 `mallMode` 只能为 `OFF`。真实企微 `externalcontact/get`、客户联系权限、欢迎语和 UnionID 获取必须使用企业真实账号验收。
