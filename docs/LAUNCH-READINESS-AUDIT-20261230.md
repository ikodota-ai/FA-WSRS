# V44 上线就绪审计报告

> 审计日期：2026-12-30
> 代码基线：`73f7be9`（`main`，与 `origin/main` 同步）
> 审计范围：V1–V44 业务代码、数据库迁移、Admin/H5/小程序构建、部署脚本、公开生产接口
> 审计方式：静态代码检查、自动化测试、构建验证、只读公开 HTTP 探测；未登录生产后台，未读取生产 `.env`，未连接生产 RDS，未执行真实付款或企微操作

## 一、总体结论

**系统已具备首期灰度/单客户上线的功能规模，但不建议在未完成下列 P0 核验前直接规模化推广或开放真实自动出款。**

按上线场景区分：

| 场景 | 当前判断 | 前提 |
|---|---|---|
| 内部演示、试用、培训 | 可以开展 | 使用演示企业；关闭真实资金通道；演示账号与平台超管分离 |
| 正式使用商品、溯源码、标签、销售/退货、仓库履约 | 完成 P0-1～P0-4、P0-6、P0-7 和主链路冒烟后可灰度 | 数据库迁移完整；账号权限正确；密钥已备份；先使用小批量正式码 |
| 开启在线充值 | 代码流程已具备，但真实微信支付未验收 | 商户号、回调、金额校验、重复回调、主动查单全部通过 |
| 开启企微领奖、红包或商家转账 | **暂不建议仅凭当前测试结果全量开放** | 必须完成真实企微身份、员工客户关系、小额付款、回调/查单/幂等和售后退货验收 |
| 开放代理商/平台子账号 | 先收紧演示重置接口并完成跨企业数据范围专项验证 | 不能只依赖“当前租户为 000000”判断平台运营权限 |
| 真实 ERP、OCR、商城主库自动同步 | 不作为首期上线阻断项 | 未完成真实厂商或商城库验收前，使用 Excel 导入、人工扫码和商品导入路径 |

V44 本身只改经营指挥舱，**没有 SQL、菜单、权限、环境变量或 Nginx 变更**。审计初次探测时生产 Admin 仍加载 V43 资源；用户随后反馈已部署，复核确认生产 Admin 的 JS/CSS 与 V44 发布包完全一致。后端 jar 实际版本和数据库迁移状态仍需在服务器/RDS 侧确认。

## 二、本次实际验证证据

| 项目 | 命令/方式 | 结果 |
|---|---|---|
| 后端业务回归 | `mvn -pl ruoyi-modules/fawrs-business test -DskipTests=false` | 91 个测试类、315 个用例，0 failures / 0 errors / 0 skipped，BUILD SUCCESS |
| Admin 单元测试 | Node `v22.22.2` 下 `npx vitest run` | 13 个文件、53 个用例全部通过 |
| Admin 生产构建 | `npm run build:prod` | 退出码 0 |
| Admin 类型检查 | `npx vue-tsc --noEmit` | 退出码 2；55 条历史错误，V44 大屏相关文件无诊断 |
| App 类型检查 | `pnpm type-check` | 通过 |
| H5 构建 | `pnpm build:h5` | 通过 |
| 微信小程序构建 | `pnpm build:mp-weixin` | 通过 |
| V44 发布包 | `deploy/out/fawrs-v44-20261230.tar.gz` | 存在，约 133 MB；SHA-256 `6d763a03752646206e50af470eae71e17ff5b32a1c7ef4391576fe6f0b4f09f4` |
| 生产后端根路径 | `GET https://fawrs.lanaoboxiang.com/prod-api/` | 200，返回框架欢迎文本；不能证明 DB/Redis/业务表正常 |
| 生产 Admin 版本 | 读取登录页资源并与 V44 包比对 | 已确认加载 `index-VRnzfq_D.js` / `index-DV8Ahcae.css`，与 V44 发布包一致；只能证明 Admin 静态资源版本 |
| 生产接口文档 | `GET /prod-api/v3/api-docs` | 200，返回约 434 KB OpenAPI 文档，建议生产关闭或限制 |
| 生产 Actuator | `GET /prod-api/actuator/health`、`/actuator/env` | 均返回 401；已启用 Basic Auth，但无法从外部确认是否使用强密码 |
| 公开租户列表 | `GET /prod-api/auth/tenant/list` | 返回 3 条租户摘要；仅含企业名、域名、租户编号，未返回联系人信息 |

说明：

- 本机默认 Node `v18.20.8` 不满足 Admin 的 `>=20.19.0` 要求，首次 Vitest 因缺少 `node:util.styleText` 未启动；切换到 `v22.22.2` 后通过。服务器若重新构建 Admin，必须使用 Node 20.19+，建议统一 Node 22 LTS。
- 测试和构建通过不等于真实微信支付、企微客户联系、短信、OSS、RDS、Redis 或生产 Nginx 已验收。
- 未对全部 147 处 `TenantHelper.ignore` 逐行做跨租户安全证明；这些调用大多用于回调、平台运营或显式指定租户，但仍是开放代理前的重点审计面。

## 三、架构与产品完整性评价

### 3.1 当前架构适合首期业务

系统采用 RuoYi-Vue-Plus 单体后端 + Vue 3 Admin + uni-app H5/小程序，当前阶段具有部署简单、事务边界清晰、排查链路短的优势。业务代码约 497 个 Java 文件、52 个 Controller，Admin 有 49 个业务页面，App 有 15 个页面，已经不是简单 Demo。

主要链路为：

1. 平台/企业/商家/门店管理端通过 Admin 调用 `/prod-api/**`。
2. 店员、店长、商家和仓管通过 `/store-api/**` 作业；除登录和品牌接口外，`StoreAuthInterceptor` 要求 `StoreLoginUser`，并非匿名开放。
3. 顾客通过签名溯源 URL、领取票据和企微身份进入 `/fawrs/qrcode/**`；支付、企微和第三方平台回调走独立免登录入口，但应分别完成验签、解密、时间戳和幂等处理。
4. 多租户插件提供基础隔离；用户、商家、门店三级可见范围和 `requestId` 幂等键补充业务数据权限与重复提交防护。
5. 支付单、码领取锁、奖项库存、预算原子扣减、账户行锁、销售周期和退货码记录构成资金/溯源码状态机的基础。

### 3.2 身份体系需要在运营文档中明确

系统同时存在 Admin 的 `SYS_USER` 与门店端的 `SALESPERSON/STORE/MERCHANT` 等主体，通知中心又通过 `NotifyPrincipalResolver` 统一接收人。这是兼容后台账号和店员体系的合理设计，但也带来“同一个人对应多个身份”的配置复杂度。

上线时必须明确：

- 企业管理员、运营、财务、仓管分别使用哪类账号；
- 商家老板、店长、店员是否共用门店端身份；
- 领奖归属只取本次上报店员，不受同单其他业绩店员影响；
- 通知接收人绑定的是哪个主体，避免“页面显示已配置，实际收不到”；
- 不要为了图方便把所有人员都塞进平台 `000000` 或给全量商家数据权限。

### 3.3 功能覆盖矩阵

| 业务域 | 当前实现 | 上线评价 |
|---|---|---|
| 平台、企业、商家、门店、仓库、子账号 | 企业开户、套餐/计费、用户商家/门店范围、平台子账号 | 主流程完整；新企业默认角色和实际授权需逐户验收 |
| 商品、SKU、条码 | 商品/sku/条码模型、Excel 新增/修改导入、模板下载 | 可作为首期商品入库路径；不同厂家条码规则按“条码原值”处理是正确的 |
| 溯源码生产 | 活动、批次、条码续号、自定义前缀、全局唯一码、批次 SKU 快照 | 已覆盖分批生产和历史码；历史缺快照数据需先修复再打印 |
| 标签与打印 | 可视化模板、二维码/文字/价格/条码、纠错等级、QR ZIP、标签图 ZIP、打印页 | 已支持保留纯 QR 和整张标签两种方式；实际纸张、打印浓度和扫码率须现场测试 |
| 销售与退货 | 店员扫码上报、多营业员、幂等提交、销售周期、逐码退货/重新激活 | 主流程完整；必须实测退货后下一周期领取和风险拦截 |
| 售后风控 | 异常次数阈值、预警、负责人、手机签名链接、解除审计、通知投递 | 代码和测试较完整；手机链接的有效期、一次性使用和负责人接收需实测 |
| 奖金池与领奖 | 固定/随机/阶梯奖项、库存、保底奖、预算、领取锁、支付单、查单 | 设计完整；核心出款状态机缺少直接自动化测试，真实资金验收是上线门槛 |
| 企微与顾客身份 | 员工企微映射、“联系我”、欢迎语、OAuth/openid/unionid 密文 | 真实客户联系权限、可见范围和 unionid 获取仍需逐企业验证 |
| 店员佣金 | 比例配置、账期、退货追回/扣回、结算、转账与审计 | 代码已具备；真实转账、账期解冻和退货追回需小额验收 |
| 商城履约 | 订单 Excel 导入、SKU 匹配、异常行、仓库拣货扫码、发货/退货 | 当前可用路径是“导入 + 仓库扫码出库核验”；不是商城主库自动同步 |
| 通知中心 | 站内、企微应用、群机器人、公众号模板、短信、小程序订阅消息 | 通道代码较多；模板审核、接收人绑定、配额和真实到达率需配置验收 |
| 计费与在线充值 | 套餐、余额、流水、充值单、微信支付/回调、手动充值 | 流程已打通；生产不能保留 mock，真实回调和金额校验需验收 |
| 平台开放能力 | OEM、License、ERP 适配器、OCR、微信第三方平台 | 属于增值/规模化能力；真实厂商和第三方授权不能视为已联通 |
| 经营大屏 | V44 统一门店/仓库/商城事件、趋势、TOP、地图、4K 适配 | 构建通过；生产 Admin 尚未更新，地图依赖公网 DataV 资源，失败有条形降级 |

## 四、P0：正式上线前必须完成

### P0-1 对齐版本、数据库迁移、菜单和套餐

**事实：** 生产 Admin 已确认更新到 V44，但后端 jar 和数据库版本无法通过公开页面确认；项目共有 V1–V43 共 43 个增量迁移，没有 Flyway/Liquibase 或统一的 schema 版本台账。历史上多次出现“服务能启动，但缺表/缺列/菜单无权限”。

**动作：**

1. 记录当前生产 jar、Admin/H5 资源版本和最近一次已成功执行的迁移。
2. 按顺序核对 V1–V43；近期重点检查 V32–V43，不得跳级、不得重复执行非幂等 `ALTER TABLE`。
3. 每个版本先跑对应 `deploy/*preflight*.sql`，执行后跑 postcheck 或等价的信息_schema 核对。
4. 核对租户套餐 `sys_tenant_package.menu_ids`、企业管理员角色和默认角色菜单。仅执行菜单 SQL 不代表老企业管理员/自定义角色已自动获得权限。
5. 新企业开户后实际验证：管理员能建角色、给员工分配菜单；新增商家/门店后，全量权限账号能自动看到，受限代管账号只能看到授权范围。
6. 全新空库可使用 `fawrs-oem-seed.sql`，但**不能再把 V1–V43 增量脚本重复跑一遍，也绝不能用于覆盖现有生产库**。

V44 无 SQL。是否部署只影响指挥舱，不影响数据库结构。

### P0-2 替换默认密钥、默认口令并限制监控/文档攻击面

**事实：**

- Sa-Token、活码主密钥、ERP 密钥在 `application.yml` / `IntegrationProperties` 中有开发默认值。
- `server/pom.xml` 的生产 profile 仍内置固定的 Actuator Basic Auth 默认值；`.env.example` 只默认关闭 Spring Boot Admin Client，并未强制覆盖监控账号。
- Actuator 暴露 `include: '*'` 且健康详情总是显示。
- 生产 `/prod-api/v3/api-docs` 可未登录访问并返回完整 OpenAPI 文档。
- 平台及演示账号的初始口令必须按实际情况更换或停用。

**动作：**

1. 确认生产 `.env` 不存在示例占位值；Sa-Token、ERP、Actuator 均使用独立强随机凭证。
2. 设置 `SPRING_BOOT_ADMIN_CLIENT_USERNAME`、`SPRING_BOOT_ADMIN_CLIENT_PASSWORD` 为强凭证，并在 Nginx 外层拒绝公网访问 `/prod-api/actuator/**`；不要只依赖已知默认密码。
3. 通过 `SPRINGDOC_API_DOCS_ENABLED=false` 关闭生产 OpenAPI，或在 Nginx 限制 `/prod-api/v3/api-docs`、`/swagger-ui/**`。
4. 修改平台超级管理员、企业管理员、演示账号和所有默认店员密码；平台超管不用于日常演示，演示只读账号单独授权。
5. 登录后台检查是否存在无关的默认启用账号、测试企业和测试门店；生产正式企业与演示数据隔离。

### P0-3 正确保护活码主密钥，且不要随意轮换

**事实：** `FAWRS_INTEGRATION_QRCODE_SECRET_KEY` 不仅用于签名，还用于加密租户 HMAC 密钥、企微 `corpSecret`、支付私钥/APIv3 密钥、顾客 openid/unionid 等。AES 实现直接使用密钥字节，因此只接受 **16、24 或 32 字节**；`.env.example` 和旧部署文档中的“32 位以上/至少 32 字节”不够严谨。

**动作：**

1. 已有生产环境沿用当前实际可用的密钥，**不要为了满足文档重新生成**。
2. 新环境使用精确 32 个 ASCII 字符的随机串；ERP 密钥按 16 字节配置。
3. 将 `/opt/fawrs/.env`、活码主密钥、支付证书/私钥、企微配置和 RDS 恢复点一起备份，并限制服务器文件权限。
4. 发布后实际打开一张历史溯源码、读取一次企微配置，确认没有 AES 解密异常。只看到后端启动成功不能证明密钥正确。

### P0-4 确认所有集成通道不是意外的 mock/demo

**事实：** `application-prod.yml` 已禁止 mock 微信能力，但 `.env.example` 中充值支付、短信、OCR、ERP 仍分别默认 `mock` 或 `demo`。

**动作：**

1. 在「配置中心」和服务器环境变量中逐项确认：充值支付、短信、OCR、ERP、小程序代发、存储、企微/转账。
2. 未接真实 ERP 时建议显式设为 `disabled` 或停用同步，避免把 Demo 成功误认为真实上报。
3. 未接 OCR 时可保留人工扫码/手输；不要为了演示开启模拟识别。
4. OSS 使用独立前缀可以共用 bucket，但应核对 AK/SK 最小权限、读写策略、CDN/HTTPS 和防盗链，避免覆盖其他项目文件。
5. 修改 `.env` 后必须重启并查看启动日志与配置中心状态。

### P0-5 真实资金活动必须通过小额验收

**事实：** 领奖、奖项库存、预算和支付状态机代码已存在，但核心 `QrcodePaymentService` / `QrcodeClaimOrderService` 缺少直接的并发、重复回调和状态迁移自动化测试；真实微信支付、商家转账、企微红包和回调均未在本轮验证。

**上线前至少实测：**

1. 一个真实测试员工、一个真实顾客、一笔最低金额活动，完成上报、加当前员工企微、领奖和付款。
2. 已添加当前员工的老顾客、添加其他员工、未添加员工、员工未配置企微 userid 四种分支。
3. 同一码双设备并发点击、重复点击、重复微信回调、回调延迟、支付结果未知、主动查单和商户单号幂等。
4. 支付失败后码锁、奖项库存和预算是否正确释放；处理中/结果未知时不得换通道重复出款。
5. 退货后重新激活、下一销售周期再次领取、风险预警拦截与负责人手机链接解除。
6. 店员佣金账期、退货追回/扣回、结算和真实转账；供应商支付主体、AppID/openid 归属、商户号产品权限必须一致。
7. 核对微信支付商户号到底支持旧现金红包还是新版商家转账，不能在失败后自动切换通道。

若上述条件尚不具备，应关闭现金活动/真实出款，仅上线商品、溯源、上报和售后流程，而不是用 mock 结果替代验收。

### P0-6 完成真实角色与业务主链路冒烟

建议使用一家新建测试企业，按真实角色执行：

1. 平台开户 → 企业管理员登录 → 建运营/财务/仓管/代理角色 → 新建商家、门店、仓库和店员。
2. 商家老板、店长、店员分别登录 H5；验证可见门店、可执行动作和越权访问。
3. 商品 Excel 新增导入、修改导入、模板下载；按真实条码建立 SKU 关联。
4. 建活动/批次 → 生成码 → 下载 QR 与标签图 ZIP → 打印一张真实标签 → 手机扫码。
5. 店员提交销售 → 后台核对销售单、溯源码状态、计费流水和 SKU 净销量。
6. 部分退货/整单退货 → 售后中心查询 → 风险事件/预警 → 解除或维持拦截。
7. 仓库发货、退货、商城订单导入和异常行处理；确认商城导入本身不重复计销售 KPI，仓库发货后只计一次。
8. 通知中心给指定接收人发送站内/企微/小程序消息，核对接收人绑定和实际到达。
9. 大屏切换门店、仓库、商城和退货事件，核对数字与明细一致。

### P0-7 确认 RDS、Redis、OSS 与恢复能力

用户已使用 RDS 统一备份，可以不部署服务器 `backup.sh`，但仍需确认：

- RDS 备份策略、保留周期、跨可用区/快照和至少一次恢复验证；
- Redis 是否仅用于缓存/锁/会话，若使用 Redis 锁，重启后的业务表现是否可接受；
- OSS 中商品图、OCR 原图和附件可访问，生产域名与证书有效；
- 应用服务器磁盘、日志增长、上传临时目录和 Java 内存参数；
- 发布前保留当前 jar、Admin、H5、`.env` 和数据库备份点，明确回滚负责人。

## 五、P1：上线后短期内应优化

### P1-1 收紧演示重置接口权限

`DemoController.java:52-58` 的 `POST /fawrs/platform/demo/reset` 只校验当前租户为 `000000`，没有 `@SaCheckPermission`。而 `DemoResetService` 明确写明手动重置“无论模式”均可执行。

**影响：** 平台子账号只要能登录并调用该接口，就可能触发演示种子重置。当前只有平台超管使用时风险可控；开放代理商/平台运营子账号前必须修复。

**建议：** 增加平台运营权限码（如 `fawrs:platform:ops`）、二次确认和操作审计；必要时再限制仅超级管理员可用。

### P1-2 默认角色不会随后续版本自动升级

`TenantDefaultRoleService.java:26-30` 只在开户时创建 `ops/finance/agent/warehouse` 四种角色，同 roleKey 已存在就跳过。后续 V36–V43 的新菜单主要靠迁移脚本给指定角色补权，不会自动同步到所有自定义角色。

**建议：** 上线前逐企业核对角色；中期建立“套餐菜单 → 默认角色模板 → 老企业增量同步预览/确认”的机制，避免每次发版后手工补权限。

### P1-3 部署健康检查过浅

`deploy/server-update.sh:9` 默认只请求 `http://127.0.0.1:8081/`，该接口返回静态欢迎文本，不检查数据库、Redis、关键表或业务 Bean。历史上已出现“部署脚本显示成功，但业务接口因缺表报 500”。

**建议：** 增加仅本机可访问的深度健康检查（DB `SELECT 1`、Redis、关键表/迁移版本），发布后再自动请求登录页、商品列表、批次列表和通知列表。资金相关环境还应检查支付配置可解密，但不要在健康接口泄露配置详情。

### P1-4 建立数据库版本台账

短期至少维护一份“已执行版本/执行人/时间/校验结果”记录和发布检查表；中期引入 Flyway，或建立 `fawrs_schema_version` 与启动时关键 schema 校验。不要让每次升级继续依赖聊天记录和人工回忆。

### P1-5 隐私日志脱敏与公开接口限流

`WechatMpPlatformService`、`AliyunSmsService`、`MpOauthService` 会记录完整 openid 或手机号；`WeworkCallbackService:90` 欢迎语失败时会记录未脱敏的 externalUserid，与项目“不明文记录”的目标不完全一致。

建议统一脱敏、限制生产日志访问，并给公开扫码、定位上报、领奖和回调入口增加按 IP/码/租户的限流与异常告警。风险解除链接已使用高熵随机 token 的 SHA-256 哈希、过期和一次性使用，这一设计应保留。

### P1-6 收紧 CORS、补充核心资金测试

`ResourcesConfig` 当前允许所有 Origin Pattern、所有请求头/方法且允许凭证。建议生产按 Admin、H5、企微业务域名建立白名单。

同时优先补以下自动化测试：

- 同一溯源码两个领取事务竞争；
- 支付成功/失败/未知/处理中状态迁移；
- 重复成功回调和重复查单；
- 预算、奖项库存和码锁释放；
- 退货后新周期领取；
- 在线充值重复回调和金额不符。

### P1-7 多实例前审查定时任务锁

当前部署为单机 systemd，可接受。若以后扩容为多实例，支付查单、风险通知、佣金结算、定位清理、微信第三方 ticket 等定时任务需要逐项确认分布式锁或数据库抢占，避免重复通知、重复查询或任务竞争。

### P1-8 重新做生产同规格性能复测

现有 `docs/PERF-REPORT.md` 是 2026-10-02 在开发 Mac、本地 MySQL、演示数据量级下生成，不能作为当前生产容量结论。上线前至少对登录、扫码解析、批次列表、报单、支付回调和大屏聚合做一轮接近生产规格的压测，并观察 RDS 慢查询、连接池、Redis 和 JVM。

## 六、P2：体验、兼容性和文档优化

1. **公开租户列表回退全量：** `AuthController.java:248-250` 在域名无匹配时返回全部企业。当前只暴露企业名、租户号和域名，但建议未登录且无已验证域名映射时返回空列表，避免企业目录被枚举。
2. **旧退货接口权限标识不一致：** `SaleController.java:36,47` 仍要求 `fawrs:return:list`，而 V36 后售后菜单使用 `fawrs:afterSale:list`。当前 Admin 售后中心走新 `/fawrs/after-sale/**`，旧接口主要影响历史脚本或外部集成，应兼容或明确废弃。
3. **文档滞后：** README 仍写“188 例”和 M1–M14；API、数据字典和部署文档未完整覆盖 V37–V44。至少补充当前版本、默认角色、账号体系、配置项、迁移记录和回滚步骤。
4. **移动端管理边界：** App 当前覆盖登录、销售/退货、营业员、佣金、通知、仓库发货/退货和商城履约，不是完整 Admin 移动后台。若“admin 也能用小程序”指完整用户、角色、套餐、活动和风控配置，需要另立阶段，不能视为已经完成。
5. **小程序真实发布链路：** `app/src/manifest.json` 的微信 AppID 为空，第三方代发场景可以由授权流程注入；但体验版必须核对 ext.json、服务器域名、业务域名、隐私协议、扫码/定位能力和真机表现。
6. **大屏外部依赖：** 地图 GeoJSON 依赖阿里 DataV，生产可考虑自托管；保留地图失败后的省份条形降级。
7. **Admin 历史 TypeScript 错误：** 当前 55 条，集中在既有工作流等模块，不阻断 Vite 构建，但应逐步清理，避免类型回归被噪声掩盖。
8. **ERP/OCR 与商城自动同步：** 适配器代码存在不等于真实厂商已认证；商城主库直连、平台级 mch_id 绑定和自动退货同步尚未形成当前可用闭环。它们不应干扰首期“Excel + 仓库扫码”的上线路径。

## 七、生产数据库只读核对清单

以下 SQL 只读取 `information_schema`，不会修改数据。先确认当前连接的是 `fawrs` 生产库。

### 7.1 检查 V32–V43 关键新表是否缺失

```sql
SELECT expected.version, expected.table_name
FROM (
  SELECT 'V32' AS version, 'qrcode_prize' AS table_name
  UNION ALL SELECT 'V33', 'qrcode_wework_customer'
  UNION ALL SELECT 'V34', 'qrcode_transfer_auth'
  UNION ALL SELECT 'V34', 'qrcode_payment_event'
  UNION ALL SELECT 'V35', 'qrcode_claim_owner_log'
  UNION ALL SELECT 'V36', 'qrcode_code_cycle'
  UNION ALL SELECT 'V36', 'sale_return_code'
  UNION ALL SELECT 'V36', 'qrcode_code_operation_log'
  UNION ALL SELECT 'V37', 'qrcode_risk_config'
  UNION ALL SELECT 'V37', 'qrcode_risk_event'
  UNION ALL SELECT 'V37', 'qrcode_risk_alert'
  UNION ALL SELECT 'V37', 'qrcode_risk_action'
  UNION ALL SELECT 'V37', 'qrcode_risk_delivery'
  UNION ALL SELECT 'V38', 'staff_commission_config'
  UNION ALL SELECT 'V38', 'staff_commission_record'
  UNION ALL SELECT 'V38', 'staff_commission_recovery'
  UNION ALL SELECT 'V38', 'staff_commission_deduction'
  UNION ALL SELECT 'V38', 'staff_payout_order'
  UNION ALL SELECT 'V38', 'staff_payout_item'
  UNION ALL SELECT 'V38', 'staff_receive_binding'
  UNION ALL SELECT 'V38', 'staff_payout_event'
  UNION ALL SELECT 'V38', 'staff_payout_audit'
  UNION ALL SELECT 'V39', 'qrcode_location_record'
  UNION ALL SELECT 'V40', 'sale_import_batch'
  UNION ALL SELECT 'V40', 'sale_import_error'
  UNION ALL SELECT 'V42', 'mall_order'
  UNION ALL SELECT 'V42', 'mall_order_item'
  UNION ALL SELECT 'V42', 'mall_import_row'
  UNION ALL SELECT 'V42', 'warehouse_shipment'
  UNION ALL SELECT 'V42', 'warehouse_shipment_item'
  UNION ALL SELECT 'V42', 'warehouse_shipment_code'
  UNION ALL SELECT 'V42', 'warehouse_order_exception'
  UNION ALL SELECT 'V42', 'mall_order_change_log'
  UNION ALL SELECT 'V43', 'notify_receiver'
  UNION ALL SELECT 'V43', 'notify_wx_binding'
  UNION ALL SELECT 'V43', 'notify_subscribe_quota'
  UNION ALL SELECT 'V43', 'notify_mp_template'
  UNION ALL SELECT 'V43', 'notify_bot'
) expected
LEFT JOIN information_schema.tables actual
  ON actual.table_schema = DATABASE()
 AND actual.table_name = expected.table_name
WHERE actual.table_name IS NULL
ORDER BY expected.version, expected.table_name;
```

注意：V37 最初创建的是 `qrcode_risk_recipient`，V43 会将其改名为 `notify_receiver`。因此上面的当前结构清单只检查 `notify_receiver`；若新旧两张表同时存在，或迁移中途失败，应先核对 V43 preflight/postcheck，不要再次执行 `RENAME TABLE`。

该查询只覆盖近期主要新表。V1–V31 的字段、索引和菜单仍需结合各版本 preflight 与迁移脚本核对，尤其是：

- `qrcode_payment_order` 是否存在且包含 V29/V32/V34/V35/V36 所需字段；
- `product.subcategory` 等 V26 商品字段是否完整；
- `qrcode_unique_code` 的批次 SKU、发号、领取锁、周期和退货字段是否完整；
- `sys_menu`、`sys_role_menu`、`sys_tenant_package` 中 V23/V24/V32–V43 的权限是否齐全。

### 7.2 查看业务菜单与角色授权

```sql
SELECT menu_id, menu_name, parent_id, perms, menu_type, status, visible
FROM sys_menu
WHERE perms LIKE 'fawrs:%'
ORDER BY menu_id;

SELECT r.tenant_id, r.role_id, r.role_name, r.role_key, r.status,
       COUNT(rm.menu_id) AS menu_count
FROM sys_role r
LEFT JOIN sys_role_menu rm ON rm.role_id = r.role_id
WHERE r.del_flag = '0'
GROUP BY r.tenant_id, r.role_id, r.role_name, r.role_key, r.status
ORDER BY r.tenant_id, r.role_sort, r.role_id;

SELECT tenant_id, package_id, package_name, status,
       CHAR_LENGTH(menu_ids) AS menu_ids_length
FROM sys_tenant_package
ORDER BY tenant_id, package_id;
```

这些结果需要对照当前版本菜单和每个企业的实际岗位检查，不能只看“记录存在”。

### 7.3 检查正式码与历史商品快照

```sql
SELECT
  COUNT(*) AS total_codes,
  SUM(c.sku_id IS NULL) AS null_sku_codes,
  SUM(bi.id IS NULL) AS missing_batch_item,
  SUM(bi.product_snapshot IS NULL) AS missing_product_snapshot
FROM qrcode_unique_code c
LEFT JOIN qrcode_batch_item bi ON bi.id = c.batch_item_id;
```

`product_snapshot` 位于 `qrcode_batch_item`，不在 `qrcode_unique_code`。该查询用于确认历史码是否缺少批次明细或商品快照。正式印刷前还应按批次、条码汇总核对 SKU、数量和缺失快照，不要在生产高峰执行大范围修复。

## 八、建议的发布顺序

1. **冻结新功能**：暂停 V45、商城自动同步和新支付方式开发。
2. **备份与版本盘点**：RDS 备份、`.env`/证书备份、记录当前 jar 和前端版本。
3. **先修安全配置**：默认口令、Actuator、OpenAPI、演示重置权限（若开放平台子账号则必须先改代码）。
4. **补齐数据库和角色**：按 preflight → 备份 → 增量 SQL → postcheck → 重新登录核对菜单。
5. **部署后端和 Admin/H5**：优先使用带旧 assets 保留和备份的 `deploy/server-update.sh`，不要手工只覆盖单个 `index.html`。
6. **执行主链路冒烟**：先测试企业、小批量码、小额资金；通过后再导入正式商品和大批量发码。
7. **观察 24–72 小时**：重点看 500、SQL 缺列、支付未知单、企微回调、通知失败、RDS 慢查询和磁盘。
8. **再逐步开放**：先销售上报和溯源，再通知/佣金，最后现金活动、代理商子账号和规模化推广。

## 九、非阻断的后续路线

以下内容可以排在稳定上线之后：

- 商城主库只读/受控写入对接、平台级 `mch_id` 绑定和自动退货同步；
- 真实管家婆/用友/金蝶厂商联调与认证；
- 百度 OCR 或大模型结构化识别升级；
- 大屏 4K/多屏定制和地图本地化；
- 更完整的移动管理后台；
- 多实例部署、分布式任务和容量压测；
- 文档、类型错误和旧接口清理。

**当前最重要的不是继续增加功能，而是把“数据库版本、密钥、权限、真实资金、备份恢复”五件事变成可重复检查的上线清单。**
