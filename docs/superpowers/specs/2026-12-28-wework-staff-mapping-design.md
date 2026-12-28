# 企微成员与门店店员集中映射设计

- 日期：2026-12-28
- 状态：业务方案已确认，待书面规格复核
- 适用范围：FA-WSRS 管理端、企业微信客户联系、溯源码领奖落地页
- 实施边界：不新增菜单、不新增数据表、不执行 SQL 迁移；复用 `salesperson.wecom_userid`、`salesperson.wecom_qr_url` 和 `fawrs:wework:config`

## 1. 背景与问题

员工归属领奖依赖 `salesperson.wecom_userid`。目前该值只能在门店店员弹窗中手工填写，企业管理员需要在企微后台和系统之间反复复制，实际配置成本高，也容易出现以下问题：

- 不知道企微成员 `userid`，无法判断成员是否具有客户联系能力。
- 同一企微成员可能被错误绑定到多个店员。
- 员工专属“联系我”二维码仍需手工获取和粘贴。
- 全局接待成员、员工映射和历史固定码字段集中在同一个表单中，语义不清。
- 未配置全局接待池时，即使领奖归属员工已经绑定，动态“联系我”仍会被全局配置检查拦截。

本次在现有「企微凭证 → 客户联系与加微意图」页内完成成员同步、店员配对、全局接待池和员工固定二维码生成，不改变领奖状态机、支付、企微回调和商城分销规则。

## 2. 目标

1. 从企业微信同步可用于客户联系的成员列表，并尽力补充姓名、头像。
2. 按商家、门店、姓名搜索系统店员，完成企微成员与店员的绑定、换绑和解绑。
3. 防止同一租户内同一企微成员重复绑定多个店员；跨租户允许相同 `userid`。
4. 将选中的企微成员保存为全局接待池 `contactUserids`，供没有明确领奖归属员工的场景使用。
5. 为已绑定店员生成并保存固定“联系我”二维码，作为动态码创建失败时的员工级兜底。
6. 保留现有门店“领奖资料”手工维护入口，但两条写入路径共用校验和 QR 失效规则。
7. 明确全局接待池、员工专属映射、历史 `contact_config_id/contact_qr_url` 的主次关系。

## 3. 非目标

- 不同步企微部门、完整通讯录、外部客户列表或在职状态。
- 不自动把同名成员绑定到店员；同名唯一时只给出推荐，必须由管理员确认。
- 不建立企微成员与系统登录账号的强制一一对应，不改变店员登录方式。
- 不新增角色、权限位、菜单或租户套餐 SQL。
- 不修改 `qrcode_add_intent`、`qrcode_wework_bind`、领取锁、支付单和欢迎语逻辑。
- 不实现二维码删除、企微后台配置清理、批量二维码下载或批量绑定。
- 不把历史全局 `contactConfigId/contactQrUrl` 改造成新的运行时主流程。

## 4. 核心概念与优先级

| 配置 | 存储 | 使用场景 | 本次定位 |
| --- | --- | --- | --- |
| 员工企微成员 | `salesperson.wecom_userid` | 当前领奖归属员工的动态“联系我”、加微校验、回调归属 | 主要配置 |
| 员工固定二维码 | `salesperson.wecom_qr_url` | 该员工动态码创建失败时的兜底展示 | 主要配置，可系统生成 |
| 全局接待池 | `tenant_wework_config.contact_userids` | 无明确 `claimSalespersonId` 时创建临时“联系我” | 保留并改为成员选择 |
| 历史固定配置 | `contact_config_id/contact_qr_url` | 早期手工配置与排障 | 收进“历史/高级选项”，不参与本次新流程 |

运行时优先级保持不变：

1. 有明确领奖归属员工：使用该员工的 `wecom_userid` 创建带 `state` 的临时“联系我”。
2. 动态码创建失败：仅当该员工同时存在 `wecom_userid` 和 `wecom_qr_url` 时展示员工固定二维码。
3. 无明确归属员工：使用全局接待池创建临时码；全局池为空时提示联系企业管理员。

历史全局固定码不自动替代员工专属二维码，也不视为顾客已经添加员工的凭证。

## 5. 权限与数据范围

### 5.1 功能权限

新接口继续放在 `WeworkConfigController`，沿用类级权限：

```text
fawrs:wework:config
```

不新增菜单、按钮权限或套餐 SQL。门店现有“领奖资料”入口仍沿用原接口和 `fawrs:store:list` 权限。

### 5.2 门店数据范围

拥有企微配置权限并不等于可以操作所有门店：

- 店员候选列表必须通过 `UserScopeService.current()` 和 `applyStoreQuery` 过滤。
- 每次绑定、解绑、生成二维码都必须根据店员的 `storeId` 重新读取门店，并调用 `checkStoreVisible(scope, merchantId, storeId)`。
- 不能只信任前端传入的 `storeId`、`merchantId` 或店员姓名。
- 请求中的 `salespersonId` 必须同时匹配当前租户和门店；不存在、跨租户、跨门店或越权均拒绝。
- 全局接待池仍属于租户级配置，其保存沿用现有 `PUT /fawrs/wework-config?section=contact` 的权限与审计方式。

## 6. 后端设计

### 6.1 企微 API 扩展

在 `WeworkApiClient` 中增加：

- `listFollowUsers(config)`：调用 `GET /cgi-bin/externalcontact/get_follow_user_list`，读取 `follow_user` 数组。
- `getUserDetail(config, userid)`：调用 `GET /cgi-bin/user/get?userid=...`，尽力读取 `name`、`avatar`；失败只影响该成员的展示信息。
- `addFixedContactWay(config, userid)`：调用 `externalcontact/add_contact_way`，固定参数为：

```text
type=2
scene=2
is_temp=false
user=[当前 userid]
skip_verify=true
remark=员工领奖联系码
```

原 `addContactWay(config, state, userIds)` 的临时码参数、`state` 和调用方保持不变，避免影响溯源码绑定与欢迎语回调。

### 6.2 同步成员

新增：

```http
POST /fawrs/wework-config/members/sync
```

处理规则：

1. 读取当前租户已保存的企微基础凭证并获取 `access_token`。
2. 获取客户联系成员 `userid` 列表；该主调用失败时返回明确错误，不修改任何本地配置。
3. 逐个尽力调用 `user/get` 补充姓名、头像。单个失败时保留 `userid`，将 `detailAvailable=false`，不使整个同步失败。
4. 合并本地店员绑定关系后返回，不把企微成员列表写入新表，也不自动保存映射。

建议响应字段：

```json
{
  "syncedAt": "2026-12-28T12:00:00",
  "members": [
    {
      "userid": "zhangsan",
      "name": "张三",
      "avatar": "https://...",
      "detailAvailable": true,
      "boundSalespersonId": 1001,
      "boundSalespersonName": "张三",
      "suggestedSalespersonId": 1002,
      "suggestionReason": "UNIQUE_NAME",
      "bindingDuplicate": false
    }
  ],
  "detailFailureCount": 0
}
```

`suggestionReason` 只允许 `UNIQUE_NAME` 或空值：当前数据范围内只有一个同名未绑定店员时返回 `UNIQUE_NAME`，仅用于前端预填推荐；已有绑定通过 `boundSalespersonId` 表示，不属于自动绑定。

同步接口是只读操作。网络失败、权限不足或部分成员详情失败都不得清空 `contactUserids`、店员 `wecom_userid` 或二维码。

### 6.3 查询可配对店员

新增：

```http
GET /fawrs/wework-config/staff?keyword=&merchantId=&storeId=&unboundOnly=
```

返回当前数据范围内的店员，字段至少包括：

```text
salespersonId、staffName、storeId、storeName、merchantId、merchantName、
status、wecomUserid、wecomQrUrl、bindingDuplicate
```

`keyword` 可匹配店员姓名、门店名称、商家名称和 `wecomUserid`；商家、门店筛选由服务端叠加数据范围条件。列表按商家、门店、店员排序，前端分页或本地筛选均可，但不得绕过服务端范围过滤。

### 6.4 保存绑定

新增：

```http
PUT /fawrs/wework-config/staff/{salespersonId}/wecom
Content-Type: application/json

{"wecomUserid":"zhangsan"}
```

允许传空字符串或 `null` 解绑。保存规则：

1. 重新校验店员归属、租户和当前用户数据范围。
2. 对 `userid` 做 `trim`，长度沿用数据库字段上限 128。
3. 同一租户内查询其他 `salesperson` 是否已经使用该 `userid`；存在则拒绝，并指出已绑定的商家/门店/店员，不自动改绑。
4. 使用按租户维度的分布式锁串行化“查重 + 更新”，避免两个管理员同时绑定同一成员。
5. 当 `wecomUserid` 发生变化或被清空时，同时清空原 `wecomQrUrl`，防止把上一个成员的二维码当作新成员兜底码。
6. 绑定成功后返回最新店员视图；不自动加入全局接待池，不自动生成二维码。

保存时不强制实时调用 `user/get` 或 `get_follow_user_list` 验证该成员是否仍在企微可见范围内。管理员可以手工输入已确认的 `userid`；保存成功只表示本地映射已建立，不代表企微权限、成员状态或客户联系能力已验证。实际生成动态码或固定码时，以企微接口返回为准。

历史数据中若已经存在重复绑定，不做批量自动清理。列表标记 `bindingDuplicate=true`；在管理员修正前保持原数据，任何新的占用或改绑仍按上述规则拦截。

门店原 `SalespersonService.updateWecomProfile` 也必须调用同一个绑定领域方法或同等校验：

- 检查同一 `userid` 是否被其他店员占用。
- 当 `userid` 变化且未提供新的 `wecomQrUrl` 时清空旧二维码。
- 保持原接口可手工填写二维码 URL 的兼容性。

### 6.5 生成员工固定二维码

新增：

```http
POST /fawrs/wework-config/staff/{salespersonId}/qrcode
Content-Type: application/json

{"forceRefresh":false}
```

规则：

1. 校验店员可见、属于当前租户且已绑定 `wecomUserid`。
2. 已有 `wecomQrUrl` 且 `forceRefresh=false` 时直接返回原 URL，避免重复在企微创建配置。
3. 需要生成时调用固定 `add_contact_way`，检查返回的 `qr_code` 非空，再保存到该店员的 `wecom_qr_url`。
4. 调用失败时保留旧 URL 和旧 `userid`，返回可操作的错误信息，不清空配置。
5. 更换 `userid` 后旧 URL 已按 6.4 清空，因此必须重新生成，不能继续复用。

接口响应：

```json
{"salespersonId":1001,"wecomUserid":"zhangsan","qrUrl":"https://..."}
```

### 6.6 运行时就绪检查修正

`QrcodeContactWayService.createOrReuse` 当前先调用 `contactReady`，而 `contactReady` 强制要求全局 `contactUserids` 非空。需调整为：

- 所有场景都要求企微基础通信配置可用。
- `claimOwner != null` 时，只要求该店员状态、门店归属和 `wecomUserid` 有效，不要求全局接待池非空。
- `claimOwner == null` 时，仍要求全局接待池至少有一个有效成员。
- 其他临时码复用、`state`、意向记录和异常删除逻辑不变。

配置详情中的 `contactReady` 继续表示“全局接待池就绪”，前端文案必须明确这一语义，不能再把它描述成所有员工映射场景的总开关。

## 7. 前端设计

### 7.1 「客户联系与加微意图」选项卡

页面按从上到下的顺序分为四个区域：

1. **基础状态与成员同步**
   - 显示企微基础连接状态。
   - “同步客户联系成员”按钮，展示同步时间、成员数量和详情失败数量。
   - 同步只刷新候选列表，不自动保存任何绑定。

2. **全局接待池**
   - 将原来的逗号分隔输入框改为支持搜索、多选、移除的成员选择器。
   - 选项来自最近一次同步结果；历史遗留但本次未返回的 `userid` 标记“当前不可用/未返回”，不得在同步失败时自动删除。
   - 保存仍调用现有 contact 分区保存接口，提交规范化后的英文逗号分隔字符串。
   - 明确提示：仅用于没有明确领奖归属员工的场景。

3. **员工映射**
   - 筛选条件：商家、门店、店员姓名/企微 `userid`、仅看未绑定。
   - 表格列：商家、门店、店员、企微成员、绑定状态、专属二维码、操作。
   - 操作包括“绑定/更换成员”“解绑”“生成二维码/查看二维码/重新生成”。
   - 绑定弹窗展示同步成员，支持按 `userid`、企微姓名搜索；成员详情缺失或列表未返回时，也允许手工输入已确认的 `userid`，并提示“本地保存后仍以企微接口校验结果为准”。
   - 同名唯一候选显示“推荐：同名店员”，仅预填选择，不自动保存；同名多个时不推荐。
   - 已存在 `wecomUserid` 的店员直接显示当前绑定；企微详情缺失时至少显示 `userid`。
   - 重复绑定、无权限、跨门店和 API 失败均展示后端返回的具体原因。

4. **历史/高级选项**
   - 默认折叠，保留 `contactConfigId`、`contactQrUrl` 和原始 `contactUserids` 高级编辑能力或只读兼容说明。
   - 标注“历史固定配置，不参与按员工创建动态码；如无排障需要请勿修改”。

### 7.2 门店店员弹窗

保留“领奖资料”弹窗作为手工补充入口：

- `wecomUserId` 和 `wecomQrUrl` 继续可编辑。
- 增加提示：推荐在「企微凭证 → 客户联系与加微意图」中同步并选择成员。
- 若修改 `userid`，明确提示原专属二维码会被清除，需要重新生成或填写。
- 保存成功后刷新店员列表；重复绑定错误直接展示。

## 8. 异常与提示

| 场景 | 系统行为 |
| --- | --- |
| `get_follow_user_list` 无权限或调用失败 | 同步失败，旧绑定和全局池保持不变；提示检查客户联系权限、企微可信 IP 和基础凭证 |
| 单个 `user/get` 失败 | 降级显示 `userid`，允许手工搜索和绑定，标记详情不完整 |
| 同名店员多个 | 不推荐、不自动绑定，由管理员按商家/门店确认 |
| `userid` 已被其他店员占用 | 拒绝保存并显示占用位置，不自动改绑 |
| 越权操作不可见门店 | 返回 403，不泄露该门店是否存在以外的经营数据 |
| 固定码生成失败 | 保留旧二维码与绑定，展示企微错误；不影响已有动态码和领奖主链路 |
| 全局池存在失效成员 | 不自动清除；创建临时码仍由企微返回错误，管理员重新同步后调整 |
| 全局池为空但员工已绑定 | 员工归属场景可继续创建动态码；无归属员工场景明确提示未配置接待成员 |

所有异常不得回显 `corpSecret`、`access_token`、回调 AESKey、证书私钥或完整请求凭证。

## 9. 测试与验收

### 9.1 自动化测试

后端至少覆盖：

- 成员列表同步成功、主接口失败不写配置、单个详情失败降级。
- 店员候选查询和写操作的商家/门店数据范围校验。
- 同名唯一仅推荐、同名多个不自动推荐。
- 重复绑定、跨租户相同 `userid`、解绑、换绑清空旧二维码。
- 固定码请求为 `is_temp=false`，动态码原请求仍为 `is_temp=true` 且携带 `state`。
- 已存在二维码且非强制刷新时不重复调用企微。
- 员工已绑定但全局池为空时，`createOrReuse` 不再被全局检查拦截；无归属且全局池为空仍拦截。
- 门店原手工资料接口与集中映射使用相同的重复绑定和 QR 失效规则。

前端至少执行类型检查和生产构建，并验证：

- 同步失败后原全局池和映射仍显示。
- 商家/门店筛选、绑定、解绑、生成和重新生成流程。
- 历史高级选项折叠且不影响分区保存。
- 店员弹窗修改 `userid` 后的提示和错误展示。

### 9.2 真实企微验收

Mock 测试不能证明真实权限。部署后需使用企业账号验证：

1. 成员出现在客户联系可用列表，`user/get` 成功或按预期降级。
2. 能完成一次店员绑定，重复绑定被拒绝。
3. 能生成固定“联系我”二维码，微信扫码可添加正确员工。
4. 员工归属活动在全局池为空时仍能生成动态码。
5. 顾客添加员工后，回调、`follow_user` 校验、欢迎语和领奖流程不受影响。
6. 企微应用是否允许读取成员详情、生成二维码和获得 `unionid`，以真实企业后台权限及返回为准。

## 10. 部署与数据影响

- 无 SQL、无表结构变更、无菜单和套餐变更。
- 只需更新后端 `ruoyi-admin.jar` 与管理端 `dist`；员工 H5/小程序和领奖 H5 不需要重新构建。
- 不修改任何租户已有商品、溯源码、领取记录、支付单或正式活动数据。
- 对历史重复绑定只标记、不自动修复；对历史 `contact_config_id/contact_qr_url` 只做界面归位，不主动删除。

## 11. 完成标准

企业管理员无需手工查询企微 `userid`，即可在一个页面完成成员同步、按门店配对、全局接待池选择和员工二维码生成；受限子账号只能操作其数据范围内的店员。员工映射与门店手工入口保持一致的唯一性和安全性，且未配置全局池不会阻断已绑定员工的正常领奖加微流程。
