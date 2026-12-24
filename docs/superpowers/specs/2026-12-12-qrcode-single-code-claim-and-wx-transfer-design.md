# 溯源码单码领奖、顾客身份审计与新版商家转账设计

日期：2026-12-12
状态：已确认书面 spec与实施计划
适用系统：FA-WSRS / FA-WRS 一物一码营销链路

## 1. 背景与目标

现有系统已经完成商品、SKU、批次发码、标签打印、店员扫码上报、概率奖池、企微红包和基础支付单能力。当前需要把领奖链路从“一次性欢迎语链接 + 单码绑定 + 每活动限领一次”升级为可重复进入、可审计、支持多码和新版微信商家转账的完整顾客闭环。

本轮目标：

1. 顾客端只使用微信/企业微信 H5，不建设顾客小程序；现有员工/门店小程序继续负责扫码报销售。
2. 不引入顾客订单、购物车或交付码，所有展示和领取都以一枚溯源码为单位。
3. 同一顾客购买多件商品时，每件商品对应一张奖品卡片；一码最多领取一次，不再限制每人每活动只能领一次。
4. 未上报的码也允许顾客添加企业微信并建立关联，但只能显示“等待门店登记”，不能创建支付单或占用奖品预算。
5. 已上报且已确认添加企业微信的顾客可以领取；采用“先领先得”，不声称系统能证明扫码者就是实际购买者。
6. 老顾客再次扫码时通过企业微信网页授权和已有顾客关系识别，不强制重复添加企业微信。
7. 已领取后的退货不追回红包；未领取且无在途支付的码退货后关闭领取资格。
8. 后台可以审计上报、扫码、加微、领取、支付和退货链路；完整企微身份需要独立权限，普通角色继续看脱敏值。
9. 保留旧版企业微信红包，新增 2025-01-15 升级后的新版“商家转账”，同时支持用户逐笔确认和首次授权后免确认转账。
10. 金额限制、活动时间、奖池库存、预算和支付结果必须保持一致，绝不能因网络异常或结果未知而换单号重复付款。

## 2. 已确认的产品边界

### 2.1 顾客与平台边界

- 领奖资金、企业微信客户联系、商户号和转账配置均属于当前企业租户，不使用平台统一商户号。
- 平台继续负责 SaaS 租户、套餐、平台 OSS、短信、OCR、支付和小程序第三方平台等平台级配置。
- 商家、门店和店员属于租户组织数据；顾客不属于商家员工账号体系，不使用后台账号登录。
- 员工扫码报销售与顾客扫码领奖是两个不同场景，即使扫描同一种二维码，也进入不同身份和页面。

### 2.2 本轮不做

- 不做顾客订单、订单列表、购物车、售后申请或顾客自行退货。
- 不做顾客小程序、顾客 App、门店交付领取码、动态二维码或双人核销。
- 不做“必须由实际购买者领取”的实名认证、购买凭证或店员指定领取人。
- 不做同一顾客跨企业统一身份；`external_userid` 只在所属企业租户内使用。
- 不做红包自动追回、退货自动扣款或微信账单文件自动勾对。
- 不做公众号/小程序 UnionID 身份体系的全量改造；若真实联调证明现有企微 `openid` 与转账 AppID 不兼容，再单独设计该身份适配，不得静默换成其他 AppID 的 `openid`。
- 不改变现有商品、发码、标签设计器、概率奖池和店员报销售的基本操作方式。

## 3. 方案比较与选择

### 方案 A：只延长现有领取票据并取消限领

- 优点：改动最小。
- 缺点：仍是一码一次性链接，老客重进、多码列表、跨码身份复用、退货展示和完整审计无法系统解决。

### 方案 B：企业顾客身份 + 单码关系 + 服务端 H5（采用）

- 在现有 `qrcode_wework_bind` 上增加稳定的企业顾客表和码访问关系。
- 继续使用现有 Java 服务端渲染 H5，不新增需要独立部署的顾客前端工程。
- 以溯源码为聚合根查询状态、奖品、支付和退货信息。
- 优点：改动集中、部署简单、适合当前扫码链路，能同时解决老客、多码和审计问题。
- 缺点：页面交互需要在现有 HTML 渲染器内扩展，复杂交互不如独立 SPA；本轮页面规模可接受。

### 方案 C：独立顾客 SPA/小程序与账户中心

- 优点：更适合复杂会员中心。
- 缺点：与“只保留 H5、不做订单体系”的决定不符，并增加构建、发布、OAuth 和多端兼容成本。

因此采用方案 B。支付通道采用“按支付单固定通道、显式配置、禁止故障自动切换”的策略，而不是多通道自动降级。

## 4. 核心概念

| 概念 | 说明 |
|---|---|
| 溯源码 | 全局唯一的商品单件凭证，对应 `qrcode_unique_code.id` 和 `unique_value`；二维码 URL 仍带 HMAC 签名。 |
| 企业顾客 | 某租户下的企微外部联系人，以 `tenant_id + external_userid_hash` 唯一识别。 |
| 码顾客关系 | 某顾客与某枚溯源码之间的扫描、添加或授权关系；同一码可有多个关系，首个成功锁码者获得领取权。 |
| 领取票据 | 绑定 `code_id + bind_id + tenant_id` 的短期签名凭证，用于欢迎语链接和无法完成网页授权时的兜底入口。 |
| 奖品卡片 | H5 展示单位，不是订单；一枚码一张卡片，包含商品快照、当前状态、溯源信息、金额和领取时间。 |
| 支付单 | 一次付款尝试及结果追踪单位，固定商户单号、通道、模式和金额；只有明确失败/取消才允许释放码锁并另建新单。 |
| 退货标记 | 最近一次退货/作废对当前码影响的状态快照；历史退货明细仍以销售退货单和 `sale_order_qrcode` 为准。 |

## 5. 端到端业务流程

### 5.1 顾客首次扫码

1. 顾客用微信扫描商品溯源二维码，进入 `/fawrs/qrcode/r?c=...&s=...`。
2. 服务端全局定位租户并验签；非法码、签名错误、活动不存在等均写异常扫码记录，不泄露码是否存在以外的内部信息。
3. 合法码写正常扫码记录，并展示品牌、商品、溯源码、查询次数及活动允许展示的商家、门店和上报时间。
4. 已领取或已退货的码可直接展示终态和溯源信息，不强制再次添加企业微信。
5. 其他状态进入企微身份识别：
   - 已有有效 H5 会话：直接识别顾客。
   - 没有会话：发起企微网页授权。
   - 网页授权暂不可用但存在有效领取票据：允许凭票据进入。
6. 新顾客展示企业微信添加二维码。二维码 `state` 关联租户、码和一次性随机串；添加回调确认后建立企业顾客和码顾客关系。
7. 已存在的企业顾客不重复展示“加微”要求，而是建立本次扫码的码顾客关系并继续。

未上报码也允许执行第 6、7 步。此时不校验“必须已上报”才显示联系二维码；添加完成后的页面只显示“已登记企业微信，等待门店登记销售”，并提供“刷新状态”和“查看我的奖品”。

### 5.2 店员上报

1. 店员在员工小程序/H5 中扫描同一枚溯源码，按现有销售上报流程提交。
2. 服务端校验 SKU、数量、活动商家范围和码状态，提交成功后将码从 `0 未上报` 翻为 `1 已上报`。
3. 保存销售单、门店、商家、上报操作人和上报时间快照，并保留 `sale_order_qrcode` 关联。
4. 仅扫码不改变状态；顾客提前扫描或加微不会把码变成已上报。
5. 店员上报成功后，顾客再次打开原链接、欢迎语链接或“我的奖品”，即可看到“待领取”。

系统不会在上报成功后自动向所有提前扫过该码的顾客群发通知，也不承诺实际购买者一定是最先扫码的人。

### 5.3 顾客领取

1. 顾客从扫码落地页、企微欢迎语或“我的奖品”进入单码详情。
2. 服务端依次校验：签名/票据、租户、活动状态和领奖时间、商家范围、退货状态、码状态、企微顾客关系、码锁、奖池、预算和最低金额。
3. 校验通过后在一个本地事务中完成：奖项预占、预算冻结、创建支付单、原子设置 `claim_inflight_no` 和 `claim_bind_id`。
4. 提交本地事务后再调用微信付款接口；远程调用不得包在数据库长事务中。
5. 同一码只有一个支付单能持有当前码锁。其他顾客此时看到“该奖品正在领取或已被领取”。
6. 逐笔确认模式下，H5 展示微信收款确认组件；前端“用户已确认”回调只用于提示和触发查单，绝不能直接把支付单标记成功。
7. 只有微信明确返回 `SUCCESS`，才把码改为 `2 已领奖`、写成功领取记录、保留奖项和预算占用。
8. 明确 `FAIL` 或 `CANCELLED` 时释放码锁、奖项预占和冻结预算，允许重新领取；`PROCESSING`、`WAIT_USER_CONFIRM`、`TRANSFERING`、`UNKNOWN`、`CANCELING` 均继续保持锁定。

### 5.4 老顾客和多商品

- 老顾客再次扫码时，通过企微 OAuth 得到同一 `external_userid`，查询 `qrcode_wework_customer` 后直接复用身份。
- 新码会新增一条码顾客关系，但不要求重新加微；外部资料拉取失败不影响已确认身份的主流程。
- “我的奖品”查询当前顾客在该租户下关联过的全部码，并按时间倒序逐码展示。
- 每枚码独立判断状态和领取资格；同一顾客可以领取多枚码，不执行每活动、每日或每人额外限次。
- 若同一顾客有十枚未领取码，页面展示十张卡片；不合并成销售订单，也不要求一次性全部领取。

### 5.5 退货、作废和重新销售

- 未上报码不存在销售退货关联，不执行退货回滚。
- 已上报、未领取且没有在途/未知支付单的码，在退货或作废成功后：
  - 码状态回到 `0 未上报`，保持可再次销售上报；
  - 写入 `return_flag=1`、退货时间和退货/作废单号；
  - 清除当前上报单号和上报时间，历史 `sale_order_qrcode` 不删除；
  - 顾客端显示“已退货，当前不可领取”，不能创建新支付单。
- 已领取码退货时保持 `2 已领奖` 和原领取信息，写入退货标记；顾客端显示“已领取”并附加“该商品已退货”标识，不自动追回红包。
- 存在处理中、待用户确认、结果未知或取消中的支付单时，继续禁止退货/作废，先完成查单或等待明确终态。
- 同一码以后再次销售并成功上报时，清除上一次 `return_flag`、退货时间和退货单号，写入新的上报快照；历史销售与退货记录仍保留。

早期讨论中的“24 小时自动释放”不再作为码或资金锁规则。由于“待上报”状态已取消，扫码不会产生临时占用；支付锁涉及真实资金，不能在 24 小时后盲目释放。只有微信明确失败/取消，或人工依据可靠查单结果完成处置后才能释放。

## 6. 单码展示状态机

数据库继续保留 `0 未上报 / 1 已上报 / 2 已领奖`，另增退货标记和支付单状态。后台与 H5 使用统一的派生展示状态，避免各页面自行解释。

| 派生状态 | 判定 | 顾客端主文案 | 可执行动作 |
|---|---|---|---|
| `WAIT_REPORT` | 码为 `0`，无退货标记 | 已登记，等待门店登记销售 | 加微/识别、刷新、查看溯源 |
| `RETURNED` | 码为 `0`，有退货标记 | 该商品已退货，暂不可领取 | 查看溯源；重新上报后自动恢复 |
| `WAIT_CLAIM` | 码为 `1`，无有效在途支付锁，无退货标记 | 门店已登记，可领取奖励 | 已加微且活动有效时显示领取按钮 |
| `CLAIMING` | 码为 `1`，存在非终态支付单或码锁 | 奖励领取中/待确认收款/结果待确认 | 查看支付进度；待确认时可重新拉起确认页 |
| `CLAIMED` | 码为 `2` 或支付单已成功 | 已于 `yyyy-MM-dd HH:mm` 领取 | 查看溯源和领取时间；非领取人看不到金额和领取人身份 |
| `CLAIMED_RETURNED` | 码为 `2`，有退货标记 | 已领取；该商品已退货 | 查看原领取信息，不显示追回提示 |

活动未开始、活动结束、奖励发完、不在商家范围等作为“当前不可领取原因”显示，不改变码的基础状态。已有在途支付单的顾客在活动结束后仍可继续确认或查询该笔已创建支付，不允许再新建其他支付单。

领取金额只返回给该码支付单对应的当前顾客。其他顾客扫码或在自己的关联列表中看到已领取码时，只显示“该码已被领取”和公开溯源信息；当前顾客查看自己的中奖卡片时可以看到金额、奖项名称和领取时间。

状态转换必须使用带原状态、码锁和支付单状态条件的更新语句。任何页面展示都不能替代数据库原子校验。

## 7. 顾客 H5 页面与路由

继续复用现有服务端 HTML 渲染方式，不新增独立顾客前端应用。页面采用移动端单列布局，沿用租户品牌名称、Logo 和主题色。

### 7.1 页面清单

| 页面 | 路由/入口 | 核心内容 |
|---|---|---|
| 扫码落地页 | `GET /fawrs/qrcode/r` | 防伪验签结果、商品与溯源信息、首次/查询次数、当前状态、加微或领取入口、我的奖品入口 |
| 企微授权回跳 | `GET /fawrs/qrcode/wework/oauth` | 校验 OAuth `state` 和 code，换取身份并回跳原码 |
| 加微页 | 落地页内状态区或独立片段 | 企业微信二维码、长按/扫码添加指引、当前码和等待说明 |
| 欢迎语票据页 | `GET /fawrs/qrcode/claim/ticket?token=...` | 校验票据后展示单码详情；可重新签发会话和新票据 |
| 单码奖品详情 | 落地页、票据页或我的奖品进入 | 商品信息、状态、金额规则、领取按钮、支付确认、领取时间和溯源 |
| 我的奖品 | `GET /fawrs/qrcode/prizes` | 当前顾客的全部单码卡片、状态筛选和空状态 |
| 支付结果片段/接口 | `GET /fawrs/qrcode/claim/result` | 返回当前支付单的展示状态；供确认页轮询或刷新，不直接判定前端成功 |
| 异常页 | 上述路由统一错误视图 | 非法链接、过期、活动结束、系统繁忙、重复领取等明确提示 |

“我的奖品”只显示当前登录顾客自己的码。不得通过修改 `codeId`、`bindId` 或 `customerId` 查看他人的奖品、external_userid、openid 或支付信息。

### 7.2 票据与会话

- OAuth `state`：服务端签名并绑定 `tenantId、codeId、随机 nonce、过期时间`，有效期默认 10 分钟；回调时校验并消费 nonce，防止 CSRF 和重放。
- 领取票据：继续使用 HMAC 签名，包含 `version、bindId、codeId、expiresAt`；有效期由平台配置 `qrcode.claim.ticket_hours` 控制，默认 24 小时。票据只能用于对应码和对应绑定，不能用于列出该顾客的其他码。
- 顾客会话：OAuth 成功后生成随机 session ID，在 Redis 保存 `tenantId、customerId、externalUseridHash、过期时间`；Cookie 设置 `HttpOnly、SameSite=Lax`，生产 HTTPS 下设置 `Secure`。默认 7 天滑动有效期。
- 会话失效不代表必须重新加微，只需重新进行网页授权；已有企业顾客关系仍保留。
- 网页授权失败但欢迎语票据有效时，可通过票据进入单码页；访问“我的奖品”仍需完成 OAuth 身份识别。

## 8. 企业顾客身份与资料

### 8.1 身份来源

1. **加微回调**：`add_external_contact` 是新顾客关系的强凭证，保存 external_userid、接待成员和 welcome code 处理结果。
2. **已有顾客 OAuth**：识别为同一 external_userid，复用租户顾客记录，不要求再次加微。
3. **有效欢迎语票据**：证明该顾客此前已完成码级绑定，可作为单码页兜底凭证。
4. **Mock**：仅在显式 `provider=mock` 或测试环境使用，生成可重复的模拟身份；生产真实通道不得自动降级为 Mock。

OAuth 识别本身不等同于新增外部联系人。本地已有该租户顾客/绑定记录时直接复用；本地没有记录时，浏览页面可以先建立未验证的码关系，但创建支付单前必须成功调用 `externalcontact/convert_to_openid` 并取得可收款 openid，以此确认外部联系人关系。转换失败时显示加微引导及具体可诊断原因，不能仅凭一个 OAuth 标识直接放款。

### 8.2 资料补全

- 顾客表保存 external_userid、稳定 SHA-256 哈希、加密 openid、昵称/备注（接口可得时）、最近接待成员 UserID、首次/最近出现时间。
- 调用外部联系人资料接口失败时，只记录可诊断原因，不阻断已确认身份、扫码、上报后的领取或支付主流程。
- 不把昵称、备注或完整 external_userid 返回到顾客 H5。

## 9. 后台查询、审计与权限

### 9.1 单码详情时间线

后台单码详情统一展示：

- 码生成、批次、SKU 和商品快照；
- 每次顾客/员工扫码的时间、场景、正常/异常、原因、IP、UA 和脱敏身份；
- 加微时间、来源、接待成员、昵称/备注和码关系；
- 最近上报销售单、商家、门店、上报操作人、上报时间；历史操作人缺失时明确显示“历史数据未记录”；
- 每次领取尝试、失败原因、奖项、金额、通道、商户单号、渠道状态、查单次数；
- 成功领取人、领取时间和支付单；
- 退货/作废时间、单号和对码的处置；
- 后续重新上报的新销售单关联。

### 9.2 完整身份查看权限

新增独立按钮权限：

```text
fawrs:qrcode:identity
```

- 扫码记录、领取记录、支付记录、导出列表默认继续展示脱敏 external_userid。
- 拥有该权限且通过原有租户/商家/门店数据范围校验的用户，可点击“查看完整身份”，通过独立接口查看 external_userid、可得的昵称/备注和接待成员。
- 接口必须再次校验数据范围，不能只靠前端隐藏按钮；查看行为写入后台操作日志，记录操作人、时间、记录类型和目标 ID，不记录完整响应。
- Excel 导出始终使用脱敏身份，不因拥有查看权限而导出完整身份。
- V33 将该权限加入企业套餐，并只自动授予现有租户的 `admin` 角色；其他自定义角色由企业管理员自行勾选。平台超级管理员按现有框架权限规则处理。

## 10. 金额、奖池与活动规则

### 10.1 取消每用户限领

- 活动新增/编辑页面移除“每用户限领次数”。
- 后端不再读取 `per_user_limit` 做拦截；数据库列暂时保留以降低回滚风险。
- V33 将所有活动的 `per_user_limit` 更新为 `0`，明确表示不按人额外限次。
- 一码一次仍由码状态、码锁和成功领取唯一键保证。

### 10.2 最低与最高金额

- 平台最低金额默认 `100` 分，即 1 元。平台配置中心新增 `qrcode.claim.min_amount_fen`，取值范围为 `100～199999` 分；环境变量 `FAWRS_INTEGRATION_QRCODE_MIN_REDPACK_FEN` 显式存在时优先于数据库配置。任何租户活动和实际发奖金额都不得低于生效下限。
- 租户新增 `transfer_single_max_fen`，用于按本商户实际开通额度配置单笔上限，默认 `20000` 分（200 元）。活动保存时校验固定奖和随机奖区间，实际发奖前再次校验。
- `0.3～2000 元`、`≥2000 元必须传姓名`等是微信支付接口规则，不是所有商户统一可用额度。本轮不收集收款人姓名，因此不配置单笔 `≥200000` 分的奖项；商户实际限额低于系统配置时以微信返回为准，不自动换通道。
- 非个体户单日额度、单笔上限和场景限额可能因商户类型、风险等级和提额结果不同，后台配置页需提示“以微信商户平台实际额度为准”。

### 10.3 奖池一致性

沿用 V32 的概率、库存、保底奖和预算规则：

- 创建支付单前预占奖项和预算；
- 成功、处理中、未知均保持占用；
- 明确失败/取消时按支付单状态守卫释放一次；
- 保底奖耗尽或预算不足时结束可领取状态；
- 历史固定/随机规则已经在 V32 纳入奖项模型，本轮不改变概率算法。

## 11. 支付通道设计

### 11.1 租户级收款模式

在现有租户企微凭证页提供四种明确模式：

| 页面选项 | 存储值 | 说明 |
|---|---|---|
| Mock 模拟 | `provider=mock` | 仅开发、演示和自动化测试，不产生真实资金。 |
| 企业微信红包 | `provider=wework` | 保留旧版 `sendworkwxredpack/queryworkwxredpack`、APIv2、PKCS12 证书和支付应用配置。 |
| 新版商家转账－逐笔确认 | `provider=wx_transfer`, `transfer_mode=confirm` | 每笔转账由用户在微信确认收款。 |
| 新版商家转账－免确认 | `provider=wx_transfer`, `transfer_mode=auto` | 首次结合转账取得用户免确认授权；授权有效后后续转账自动发起。 |

活动不单独选择支付通道。支付单创建时固化 `channel、transfer_mode、appid、mch_id`，后续查单和回调按支付单自己的通道处理。

存在处理中、待确认、未知或取消中的支付单时，不允许切换收款模式或商户号，避免旧单使用新配置查询。证书、APIv3 密钥等轮换可以更新，但必须保持同一商户主体可查询旧单。

### 11.2 新版转账配置

复用现有 `mch_id、api_v3_key_enc`，新增：

- `transfer_appid`：收款 `openid` 所属 AppID，必填；可以是经微信支付认可并与商户绑定的公众号/小程序/企业微信 AppID。
- `transfer_scene_id`：转账场景 ID，按商户平台审核结果填写。
- `transfer_scene_report`：场景报备信息 JSON，按微信要求上传并在保存时校验 JSON 格式和必要字段。
- `merchant_private_key_enc`：商户 API 私钥，使用现有租户密钥加密体系保存。
- `merchant_cert_serial`：商户证书序列号。
- `wechatpay_public_key_id`：微信支付公钥 ID。
- `wechatpay_public_key` 或加密保存的公钥内容：用于回调和响应验签。
- `transfer_single_max_fen`：本商户单笔业务上限。

管理端只返回 `hasMerchantPrivateKey、hasWechatpayPublicKey` 等布尔值；私钥、APIv3 密钥和任何 secret 不回显。保存时留空表示保持原值。

`openid` 继续优先由 `externalcontact/convert_to_openid` 获取并加密缓存。`transfer_appid` 必须与该 `openid` 的归属一致。企业 corpid 只有在微信真实链路验证可作为该 AppID 时才可填入；系统不把这一假设写死，也不在失败后改用其他公众号/小程序的 openid。真实凭证联调是启用该模式的发布门禁。

### 11.3 新版接口范围

按 2025-01-15 升级后的新版“商家转账”实现，不使用旧“企业付款到零钱”接口：

- 发起普通转账：`POST /v3/fund-app/mch-transfer/transfer-bills`
- 按商户单号查单：`GET /v3/fund-app/mch-transfer/transfer-bills/out-bill-no/{out_bill_no}`
- 首笔转账同时获取免确认授权：`POST /v3/fund-app/mch-transfer/transfer-bills/pre-transfer-with-authorization`
- 单独申请免确认授权：`POST /v3/fund-app/mch-transfer/user-confirm-authorization`
- 授权后转账：`POST /v3/fund-app/mch-transfer/transfer-bills/transfer`
- 查询免确认授权：`GET /v3/fund-app/mch-transfer/user-confirm-authorization/out-authorization-no/{out_authorization_no}`

这些调用封装在独立 `WxTransferGateway` 中，与旧 `WeworkRedpackGateway` 并列。请求签名、Authorization 头、时间戳、随机串、响应验签和 APIv3 AES-GCM 解密集中处理；业务服务不拼接微信签名细节。

### 11.4 逐笔确认

1. 后端创建转账单并调用普通转账接口。
2. 微信返回 `WAIT_USER_CONFIRM` 和 `package_info` 时，保存渠道状态与 package 信息，支付单仍为本地 `PROCESSING`。
3. H5 初始化时由后端使用企微 `cgi-bin/get_jsapi_ticket` 获取并缓存 jsapi_ticket，按当前页面 URL 生成 JS-SDK 签名；ticket、access_token 和 secret 不下发浏览器。随后通过微信内置环境的 `WeixinJSBridge.invoke('requestMerchantTransfer', {mchId, appId, package})` 拉起确认页。
4. 用户确认、取消或关闭页面后，H5 调用结果查询；前端回调参数不作为资金状态依据。
5. 若用户关闭页面但未取消，可在单码详情再次进入确认；后端使用原商户单号和已保存的 package 信息，不重新发起转账。

### 11.5 免确认授权

1. `auto` 模式先按 `tenant_id + mch_id + appid + external_userid_hash + scene_id` 查找有效授权。
2. 没有有效授权时，首笔转账走“转账并获取授权”的组合接口；用户仍需完成一次授权确认。
3. 授权结果通过查询和回调确认后，保存 `out_authorization_no、authorization_id、渠道状态和时间`。
4. 后续转账使用授权后转账接口，不再要求用户逐笔确认。
5. 授权失效、撤销或微信明确返回不可用时，展示可诊断原因；不得静默切换到旧红包、逐笔确认或其他商户号。下一次新的支付尝试可在同一 `auto` 模式下重新发起授权流程，但任何已创建且结果未知的支付单仍只能查原单。

### 11.6 支付状态映射

| 微信渠道状态/情形 | 本地状态 | 是否释放码锁和预算 | 后续动作 |
|---|---|---:|---|
| `ACCEPTED` | `PROCESSING` | 否 | 定时查单 |
| `PROCESSING` | `PROCESSING` | 否 | 定时查单 |
| `WAIT_USER_CONFIRM` | `PROCESSING` | 否 | 保存 package，允许重新拉起确认 |
| `TRANSFERING` | `PROCESSING` | 否 | 定时查单 |
| `SUCCESS` | `SUCCESS` | 否，转为已消耗 | 码置已领奖并写成功记录 |
| `FAIL` | `FAILED` | 是 | 保存失败码和原因，允许新支付尝试 |
| `CANCELING` | `PROCESSING` | 否 | 继续查单 |
| `CANCELLED` | `FAILED` | 是 | 记录用户/渠道取消，允许重新领取 |
| 请求超时、连接异常、`SYSTEM_ERROR`、无法解析或 `UNKNOWN` | `UNKNOWN` | 否 | 只用原商户单号查单，禁止换单重发 |

只有 `SUCCESS` 是成功终态。`FAIL/CANCELLED` 是明确失败终态；其他状态均不得被前端或定时任务擅自判定为成功或失败。

### 11.7 回调与查单

回调路径：

```text
POST /fawrs/qrcode/wx-transfer/callback/{tenantId}
```

处理要求：

1. 根据路径租户加载该租户微信支付公钥和 APIv3 配置，校验签名、时间戳、随机串和重放。
2. 使用 APIv3 密钥 AES-GCM 解密资源体，核对 `mchid、appid、out_bill_no、金额` 与本地支付单。
3. 以 `tenant_id + event_id` 做事件幂等；重复事件返回成功响应，不重复执行状态推进。
4. 回调与主动查单并发时，通过支付单条件更新保证只推进一次；终态不可被旧事件覆盖。
5. 处理失败返回非 2xx，让微信重试；已经成功处理的重复回调返回微信要求的成功响应。
6. 保留回调事件 ID、类型、商户单号、渠道状态和处理结果；原始密文不作为普通业务日志输出。

定时任务继续扫描 `PROCESSING/UNKNOWN` 且到达 `next_query_time` 的支付单。建议前 10 分钟每 30 秒查询，随后按 1、5、15 分钟退避，最长间隔 1 小时；不因为超过 24 小时就自动判定失败或释放。后台保留“同步结果”人工操作。

## 12. 数据库设计

生产为 MySQL 5.7，不使用 MySQL 8 专属语法。所有新表带 `tenant_id` 并沿用现有租户拦截规则；全局身份查询必须显式使用 `TenantHelper.ignore/dynamic`。

### 12.1 V33：顾客身份、退货与审计

新增 `qrcode_wework_customer`：

| 字段 | 关键约束/用途 |
|---|---|
| `id` | 主键 |
| `tenant_id` | 租户 |
| `external_userid` | 企微外部联系人 ID，后台受权限控制展示 |
| `external_userid_hash` | SHA-256，用于稳定查询和唯一约束 |
| `openid_enc` | 企微转换后的 openid，加密保存 |
| `openid_error` | 最近一次转换失败原因 |
| `nickname` / `remark` | 可得的企微资料，失败可为空 |
| `contact_userid` | 最近接待成员 UserID |
| `relation_status` | 顾客关系状态，先记录 `ADDED/UNKNOWN`，不虚构实时删除状态 |
| `first_bind_time` / `last_seen_time` | 首次绑定和最近识别时间 |
| `create_time` / `update_time` | 时间戳 |

唯一键：`uk_qwwc_tenant_hash(tenant_id, external_userid_hash)`。

扩展 `qrcode_wework_bind`：

- `customer_id bigint null`；
- `bind_source varchar(20) not null default 'ADD_EVENT'`；
- `verified char(1) not null default '1'`；
- `contact_userid varchar(64) null`；
- `last_seen_time datetime null`；
- 增加 `(tenant_id, code_id, external_userid_hash)` 索引。

扩展 `qrcode_scan_log`：

- `customer_id bigint null`，已识别身份的扫码记录可关联顾客；匿名首次扫码仍为空。

扩展 `qrcode_claim_log`：

- `bind_id bigint null`；
- `customer_id bigint null`；
- `external_userid_hash char(64) null`；
- 增加 `(tenant_id, external_userid_hash)` 和 `bind_id` 索引。

扩展 `qrcode_unique_code`：

- `report_merchant_id bigint null`；
- `report_store_id bigint null`；
- `report_operator_type varchar(20) null`，取值 `merchant/store/staff`；
- `report_operator_id bigint null`；
- `report_operator_name varchar(64) null`；
- `return_flag char(1) not null default '0'`；
- `return_time datetime null`；
- `return_order_no varchar(64) null`。

`report_operator_id` 的取值规则：店员身份保存 `salespersonId`，商家/门店身份保存后台登录 `userId`；`report_operator_name` 保存提交时的展示名。销售单上选择的多个营业员仍可从 `sale_order_salesperson` 查询，不与“本次提交操作人”混为一谈。

数据迁移：

1. 按 `tenant_id + external_userid_hash` 从历史绑定回填顾客表；历史 hash 为空时使用 `SHA2(external_userid, 256)`。
2. 回填历史绑定的 `customer_id`，来源统一记为 `LEGACY`、已验证；新数据的来源只使用 `ADD_EVENT/OAUTH_EXISTING/MOCK`。
3. 按最近有效上报销售单回填 `report_merchant_id/report_store_id`；历史操作人无法可靠确定时保持为空。
4. 对当前为 `0 未上报` 且存在历史 `sale_order_qrcode` 关联的码，若最近关联销售单状态为 `voided/partial_returned`，回填 `return_flag=1`，并以该销售单 `update_time` 作为保守的退货时间；`return_order_no` 留空，因为无法从现有数据确定具体退货单号。已领取码不根据整单退货数量猜测是哪一枚被退，保持原退货标记为 `0`，后续新退货准确记录。
5. `update qrcode_activity set per_user_limit = 0`；代码不再使用该字段。
6. 新增菜单 ID `901303` 的“顾客完整身份”按钮，权限为 `fawrs:qrcode:identity`；加入包含活码菜单的租户套餐，只自动授予租户 `admin` 角色。若预检发现该 ID 已被其他菜单占用，则停止迁移并人工改用尚未占用的 ID，不得静默覆盖现有菜单。
7. 在 `fawrs_platform_config` 写入 `qrcode.claim.min_amount_fen=100` 和 `qrcode.claim.ticket_hours=24`，已存在时不覆盖。

### 12.2 V34：新版商家转账

扩展 `tenant_wework_config`：

- `provider varchar(20)`，容纳 `wx_transfer`；
- `transfer_mode varchar(20) null`；
- `transfer_appid varchar(64) null`；
- `transfer_scene_id varchar(64) null`；
- `transfer_scene_report text null`；
- `merchant_private_key_enc text null`；
- `merchant_cert_serial varchar(128) null`；
- `wechatpay_public_key_id varchar(128) null`；
- `wechatpay_public_key_enc text null`；
- `transfer_single_max_fen int not null default 20000`；
- `update_time` 已存在则复用。

扩展 `qrcode_payment_order`：

- `transfer_mode varchar(20) null`；
- `mch_id varchar(32) null`，新支付单创建时固化；
- `appid varchar(64) null`；
- `channel_status varchar(40) null`；
- `package_info varchar(1024) null`；
- `customer_id bigint null`；
- `authorization_id varchar(128) null`；
- 增加 `(tenant_id, channel_status, next_query_time)` 索引。

新增 `qrcode_transfer_auth`：

- `id、tenant_id、customer_id、external_userid_hash、mch_id、appid、scene_id`；
- `out_authorization_no varchar(64) not null`；
- `authorization_id varchar(128) null`；
- `channel_status varchar(40) not null`；
- `request_time、success_time、expire_time、create_time、update_time`；
- `uk_qwta_out_no(out_authorization_no)`；
- 有效授权查询索引 `(tenant_id, mch_id, appid, external_userid_hash, scene_id, channel_status)`。

新增 `qrcode_payment_event`：

- `id、tenant_id、event_id、event_type、mch_bill_no、channel_status、process_status`；
- `create_time、update_time`；
- `uk_qwpe_tenant_event(tenant_id, event_id)`；
- `mch_bill_no` 查询索引。

如果预检发现生产已有同名列或索引，必须跳过对应 ALTER，不得重复执行。迁移和预检 SQL 分开提供，并重新生成 OEM 种子。

## 13. 后端接口调整

### 13.1 顾客端

- 扩展现有 `/r`、`/claim`、`/claim/ticket`、`/claim/do` 和 `/wework/oauth`，保持旧二维码 URL 兼容。
- 新增 `GET /fawrs/qrcode/prizes`。
- 新增 `GET /fawrs/qrcode/claim/result`：会话访问时传 `codeId`，欢迎语票据访问时传 `token`，两者必须且只能提供一种；只能查询当前会话/票据对应的码和支付单。
- 新增 `POST /fawrs/qrcode/wx-transfer/callback/{tenantId}` 并加入匿名回调白名单，但不加入后台登录拦截的通用放行规则。
- Mock 加微和 Mock 支付继续只由显式 Mock 配置启用。

### 13.2 管理端

- 活动保存/详情移除 `perUserLimit` 的必填和默认值；为兼容旧前端，请求若仍携带该字段也忽略，不恢复限次。
- 企微配置 DTO/VO 增加新版转账字段和 `hasXxx` 状态，不回显密钥。
- 记录分页和详情 VO 增加：`displayStatus、returnFlag、returnTime、returnOrderNo、reportStoreName、reportOperatorName、customerId、bindId、channelStatus`。
- 新增 `GET /fawrs/qrcode/record/identity?type=claim|payment|bind&recordId=...`，要求 `fawrs:qrcode:identity` 和数据范围权限。历史记录没有 `bind_id/customer_id` 关联时返回“历史数据未保存完整身份”，不得把脱敏字符串反查或猜测为完整身份。
- 支付记录继续支持原“同步结果”，并展示渠道原始状态；未知单不得提供“换单重发”按钮。

## 14. 安全、并发与资金一致性

1. 所有匿名 H5 接口先验签或验票，再定位租户；不能信任 URL 中的租户、商家、门店或用户 ID。
2. 商户单号继续使用 `mchId + yyyyMMdd + 10 位支付单 ID` 的既有规则，并保证数据库唯一；不同支付尝试必须使用新单号，同一支付尝试的所有重试和查单必须复用原单号。
3. 码锁更新条件至少包含 `id + status=1 + claim_inflight_no IS NULL`；成功日志的 `success_uk=uniqueValue` 唯一约束继续作为最后防线。
4. 奖项库存和预算释放必须以支付单从非终态到明确失败终态的条件更新为门槛，重复回调、重复查单和人工同步不得重复释放。
5. 支付回调验签、解密、金额核对和事件幂等缺一不可。
6. 完整身份接口和后台导出都必须经过租户隔离与门店数据范围过滤；导出始终脱敏。
7. 对领取、OAuth 和票据校验失败记录异常扫码/拒绝日志；日志不记录 secret、私钥、APIv3 密钥、完整 openid 或回调密文。
8. 同一顾客多码领取、同一码并发领取、回调与查单竞争均纳入自动化测试。

## 15. 测试与验收

### 15.1 自动化测试

至少覆盖：

- 未上报扫码可加微但不能创建支付单、预占奖项或冻结预算。
- 已上报、已加微但未实际购买的用户可以按先领先得规则领取；系统记录其身份。
- 两个顾客并发领取同一码，只允许一个支付单持锁，另一个明确提示已被领取/处理中。
- 同一顾客领取多个码成功，第二件不再触发活动限领。
- 老顾客第二次扫码不新增重复顾客，也不重复要求加微；新码生成独立码关系。
- 无效/过期 OAuth state、伪造票据、跨码票据和跨租户访问被拒绝。
- 未领取退货后不可领取；重新上报后可领取；已领取退货不改变成功状态且不追回。
- 处理中、待确认、未知和取消中不释放码锁；失败和取消只释放一次。
- 网络超时后继续使用原商户单号，不创建第二笔付款。
- 新版转账各状态映射、回调验签/解密/重复事件/乱序事件/金额不符。
- 免确认授权首次建立、后续复用、失效后不自动切换通道。
- 最低金额和单笔上限在活动保存与发奖前均生效。
- 完整身份权限、租户隔离、门店数据范围、操作审计和脱敏导出。
- V33/V34 在 MySQL 5.7 测试库可重复执行预检，全新库迁移与存量库迁移结果一致。

### 15.2 页面与人工验收

使用 Mock 通道走通：首次扫码 → 加微 → 等待上报 → 店员上报 → 顾客刷新 → 多码领取 → 我的奖品 → 成功/失败/取消 → 退货。

使用真实企业租户做小额联调：

1. 旧企微红包至少验证一笔查询或明确的配置失败提示。
2. 新版逐笔确认完成一笔 1 元转账，验证确认页、回调、查单和后台状态。
3. 新版免确认完成首次授权及第二笔自动转账。
4. 验证老顾客从企微对话重新进入、多码卡片和重复扫码。
5. 验证完整身份权限只对授权角色可见，普通账号和导出保持脱敏。

真实联调若暴露 `convert_to_openid` 与 `transfer_appid` 不兼容，应停止启用新版转账并保留 Mock/旧红包，不得通过更换 AppID 或伪造 openid 绕过。

## 16. 发布、兼容与回滚

1. 发布前先执行 V33/V34 预检，核对列、索引、菜单和历史数据数量；生产已有 V32 时不得重复执行 V32。
2. 先执行向后兼容的数据库迁移，再发布后端和 Admin；员工小程序接口保持兼容，无需为顾客 H5 单独发布小程序。
3. 新配置为空时继续使用现有 Mock/旧企微红包逻辑；未完成真实凭证验证的租户不得切换到 `wx_transfer`。
4. 升级前检查是否存在非终态支付单。回滚后端前先暂停新建领取并等待/查明这些订单；回滚代码不得删除新增列或修改历史支付单。
5. 若必须回滚到不认识 `wx_transfer` 的旧版本，先在无在途订单的前提下切回旧通道或 Mock，再回滚应用；数据库新增字段可保留。
6. 发布后更新 `docs/PRD.md`、`docs/API.md`、`docs/DATA-DICTIONARY.md`、`docs/WECHAT-COM-MAPPING.md`、`docs/DEPLOY.md` 和 Admin 配置页说明。

## 17. 完成定义

本轮只有同时满足以下条件才算完成：

- 顾客可从原二维码、企微欢迎语和“我的奖品”重复进入，多码状态和领取记录正确。
- 未上报、待领取、领取中、已领取、已退货及已领取后退货均有明确页面和后台口径。
- 每活动每人限次不再生效，一码一次和并发防重仍然可靠。
- 完整身份查看具备独立权限、数据范围和审计，默认列表与导出保持脱敏。
- 旧企微红包保持可用，新版逐笔确认和免确认均有实现、测试及真实小额验证记录。
- 所有未知支付结果只查原单，不存在自动换通道、换商户单号或重复付款路径。
- 后端测试、Admin 构建和必要的员工端 H5/小程序构建通过，MySQL 5.7 迁移与生产部署说明经过核对。
