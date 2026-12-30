# V43 统一通知中心设计

日期：2026-12-30

## 1. 目标与边界

把现有财务提醒、售后风险通知和手动政策通知统一到可查询、可选择、可追踪的通知中心。管理员、运营、库管、门店店员以及需要接收通知的门店/商家账号使用同一套主体与已读模型。

本期通道：

- `IN_APP`：站内收件箱，Admin 与小程序按主体共享已读状态。
- `WECOM`：企业微信应用消息，发给企业成员 `userid`。
- `WECOM_BOT`：企业微信群机器人，按群 Webhook 发送。
- `WECHAT_MP`：现有公众号模板消息。
- `SMS`：现有阿里云短信。
- `MP_SUBSCRIBE`：企业小程序订阅消息，按店员/管理员的主动授权和剩余配额发送。

不包含：完整 Admin 移动后台、顾客领奖订阅消息、定时群发、复杂部门规则、厂商离线推送、企微群机器人 @ 所有人。

## 2. 通知主体

`principalType + principalId` 唯一标识一个收件主体：

| 类型 | 来源 | 使用端 |
|---|---|---|
| `SYS_USER` | `sys_user.user_id` | 企业管理员、运营、库管等；Admin 与企业员工小程序共用 |
| `SALESPERSON` | `salesperson.id` | 门店店员小程序 |
| `STORE` | `store.id` | 门店账号，预留并支持手动选择 |
| `MERCHANT` | `merchant.id` | 商家账号，预留并支持手动选择 |

同一自然人拥有多个主体账号时不自动合并，避免越权读取。平台 `000000` 不使用租户小程序订阅链路。

## 3. 数据模型

### 3.1 `notify_log` 扩展

每条记录表示一次通道投递。`IN_APP` 记录同时就是收件箱消息，不另建消息表。

新增：`batch_no`、`principal_type`、`principal_id`、`recipient_name`、`title`、`content`、`biz_type`、`biz_id`、`link`、`read_time`。

索引：`(tenant_id, channel, principal_type, principal_id, read_time)`、`(batch_no)`。

### 3.2 `qrcode_risk_recipient` 升级为 `notify_receiver`

保留原表全部字段和数据，表改名为 `notify_receiver`，新增：

- `principal_type/principal_id`：可空，手工外部联系人可为空。
- `scenes`：逗号分隔场景；历史数据初始化为 `risk_alert`。

`channels` 增加 `IN_APP`、`MP_SUBSCRIBE`。`WECOM_BOT` 属于群配置，不作为个人接收人通道。

### 3.3 小程序绑定与配额

`notify_wx_binding`：保存租户、主体、小程序 AppID、加密 `openid`、`openid_hash`、状态。唯一键为 `(tenant_id, principal_type, principal_id, appid)`。

`notify_subscribe_quota`：按绑定、场景、模板保存剩余次数。用户每接受一次授权增加配额；发送成功扣减，失败不扣减。

`notify_mp_template`：租户级场景模板，保存 `scene/template_id/page/title_key/content_key/time_key/status`。不同企业小程序允许使用不同模板 ID 和关键词字段。

### 3.4 企微群机器人

`notify_bot`：`tenant_id/name/webhook_cipher/scenes/status`。Webhook 加密保存，列表不回显完整地址，可测试发送。

## 4. 后端接口与权限

### 4.1 我的收件箱

Admin 使用 `/fawrs/notify/inbox`，小程序使用 `/store-api/notify`，均只要求登录，不要求 `fawrs:notify:list`。

- 分页、未读数、单条已读、全部已读。
- 只能读写当前主体、当前租户的 `IN_APP` 日志。
- 已读操作幂等；全部已读只更新当前主体未读记录。

### 4.2 通知管理

在现有 `/fawrs/notify` 下提供：

- 主体选项：按关键字返回系统用户、店员、门店、商家，并带回已有接收人配置。
- 接收人增删改查：系统用户自动带手机号，店员自动带企微 `userid`，其余允许人工补录。
- 手动发送：`fawrs:notify:send`，选择接收人、机器人群、标题、正文和链接。
- 机器人与小程序模板配置：`fawrs:notify:config`。

企业管理员默认拥有发送和配置权限；运营默认拥有发送权限，配置权限可由角色管理重新分配。平台仍可查看跨租户日志，但不能借用租户身份读取个人收件箱。

## 5. 发送策略

每个接收人的多个通道相互隔离，任一通道异常不影响其他通道。每次业务事件生成 `batchNo`，便于追踪同一通知的多通道结果。

- 手动通知：按所选接收人的 `channels` 发送，并发送到所选启用机器人。
- 售后风控：继续使用现有风险规则、一次性处理链接和 `qrcode_risk_delivery`；`IN_APP` 写入当前关联主体的收件箱，`MP_SUBSCRIBE` 按主体发送，`WECOM_BOT` 按机器人订阅的 `risk_alert` 场景发送。
- 财务提醒：若场景已配置 `notify_receiver`，按场景接收人发送；未配置时保留原 `tenant_notify` 与租户联系人手机号回退，避免升级漏发。
- 小程序订阅：模板未配置、未绑定、配额为 0 或微信返回用户拒收时记失败/跳过；`IN_APP` 不受影响。
- 机器人：按 `scenes` 接收自动事件；手动发送只选本次指定机器人。

Admin 的 `SSE` 仅向 `SYS_USER` 推送轻量 `fawrs-notify` 事件，收到后刷新未读数。店员和其他端在消息页 `onShow` 及下拉刷新时查询，不建立新的推送连接。

## 6. Admin 与小程序页面

Admin 顶部通知弹层改为真实未读消息，支持单条已读、全部已读、进入通知中心。原通知记录页升级为：

- `我的消息`：标题、内容、时间、业务链接、未读状态。
- `发送记录`：按场景、通道、状态筛选和失败重发。
- `接收人`：从系统用户/店员/门店/商家选择并配置通道。
- `群机器人`：名称、场景、启停、测试。
- `小程序模板`：场景、模板 ID、跳转页、关键词字段。
- `发送通知`：手动编辑标题、正文、链接并选择接收人和群。

小程序新增“消息中心”，首页和我的页面提供入口；消息详情直接展示正文，业务链接仅允许系统内相对路径。微信内显示“开启小程序提醒”，通过 `uni.requestSubscribeMessage` 请求授权并把结果上报服务端。

## 7. 安全与兼容

- 不在日志和页面回显完整 Webhook、`openid` 或密钥；`openid` 加密保存。
- 手动链接只允许 `/` 开头的站内路径，禁止外部 URL 和 `javascript:`。
- 所有查询显式限制 `tenant_id`；异步发送使用 `TenantHelper.ignore` 并写入明确租户。
- V43 SQL 不可重复执行，提供预检；OEM 种子由 V1–V43 全量重建。
- 旧 `notify_log` 没有主体字段，只出现在发送记录，不进入任何个人收件箱。

## 8. 验收

1. 管理员、库管、店员分别只能看到自己的站内消息，Admin 已读后小程序同步为已读。
2. 跨租户读取、标记他租户消息和外部链接均被拒绝。
3. 手动通知可同时产生站内、企微/公众号/短信/订阅和机器人结果；单通道失败不阻断其他通道。
4. 风控通知的 `IN_APP` 可打开对应一次性处理链接，原有风控送达记录仍存在。
5. 财务提醒在未配置新接收人时保持旧回退路径。
6. 订阅授权增加配额，发送成功扣减，配额为 0 不调用微信。
7. 历史风险接收人升级后仍保留姓名、手机号、企微、公众号和通道。
8. MySQL 5.7 全量迁移、OEM 空库导入、后端测试、Admin 测试与三端构建通过。
