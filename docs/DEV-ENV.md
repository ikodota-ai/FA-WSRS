# FA-WSRS 开发环境与运行手册

> 2026-10-01 实测通过（本机 macOS 12.7 x86_64）。

## 1. 本机环境

| 组件 | 实际情况 | 说明 |
|---|---|---|
| JDK | 25.0.2（编译/运行实测通过）；备用 JDK 17.0.20.1 在 `~/dev/tools/jdk-17.0.20.1+1/Contents/Home` | 生产建议 JDK 17（用 `JAVA_HOME` 指向备用路径） |
| Maven | 3.9.12；已配 `~/.m2/settings.xml` 阿里云镜像 | — |
| MySQL | 5.7.10 `/usr/local/mysql/bin/mysql`，root/133301 | **服务器默认 latin1**：所有连接必须带 `--default-character-set=utf8mb4`（JDBC 已配 `characterEncoding=UTF-8`） |
| Redis | 7.4 本机 6379，**无密码** | 配置里密码项必须**整行删除**（留空字符串会导致 Redisson AUTH 失败） |
| Node/pnpm | 18.20.8 / 10.33.0 | 前端构建后期使用 |

## 2. 数据库

```bash
# 建库（已执行）
mysql -uroot -p133301 --default-character-set=utf8mb4 -e \
 "CREATE DATABASE fawrs DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
  CREATE DATABASE fawrs_test DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;"
# 导入框架表（已执行，25 张）
mysql -uroot -p133301 fawrs --default-character-set=utf8mb4 < server/script/sql/ry_vue_5.X.sql
```

> ⚠️ 切记带 `--default-character-set=utf8mb4`，否则中文全部乱码且可能报 Data too long。
> 建议（可选）：在 `/etc/my.cnf` 加 `character-set-server=utf8mb4` 后重启 MySQL，一劳永逸。

## 3. 构建与运行（server/ = RuoYi-Vue-Plus 5.6.2 裁剪版）

```bash
cd server
mvn -T 1C -P dev -DskipTests clean package        # 全量构建
java -jar ruoyi-admin/target/ruoyi-admin.jar --server.port=8081
```

- **端口用 8081**：本机 8080 被另一个 RuoYi 项目（openjdk-24 运行的 ruoyi-admin.jar）占用，勿动。
- 已裁剪模块：ruoyi-extend（监控/snailjob）、ruoyi-demo、ruoyi-job、ruoyi-workflow。
- dev 环境已关闭：验证码（captcha.enable=false）、接口加密（api-decrypt.enabled=false）、监控客户端、snailjob。

## 4. 验证（已实测通过）

```bash
# 登录（默认 admin/admin123，租户 000000）
curl -X POST http://localhost:8081/auth/login \
  -H "Content-Type: application/json" -H "clientid: e5cd7e4891bf95d1d19206ce24a7b32e" \
  -d '{"tenantId":"000000","username":"admin","password":"admin123","clientId":"e5cd7e4891bf95d1d19206ce24a7b32e","grantType":"password"}'
# 携带返回的 access_token：
curl http://localhost:8081/system/user/getInfo \
  -H "Authorization: Bearer <token>" -H "clientid: e5cd7e4891bf95d1d19206ce24a7b32e"
```

## 5. 关键配置位置

- 数据源/Redis：`server/ruoyi-admin/src/main/resources/application-dev.yml`
- 多租户/验证码/加密开关：`server/ruoyi-admin/src/main/resources/application.yml`
- 生产配置：`application-prod.yml`（部署前再配）

## 6. 工程约定与排障笔记（2026-10-01 集成测试落地沉淀）

- **Token 请求头**：sa-token 配置 `token-prefix: Bearer`（common-satoken.yml 内置），所有受保护接口必须带 `Authorization: Bearer <token>` + `clientid` 头（与 token 内 clientid 一致，否则 401）。门店端 clientid 固定 `fawrsapp`。
- **跑测试**：根 pom 默认 `skipTests=true` 且 surefire 按 `<groups>${profiles.active}</groups>` 过滤 JUnit5 标签。测试类必须加 `@Tag("dev")`；命令：`mvn -P dev -pl <module> -am test -Dtest=XxxTest -DskipTests=false -Dsurefire.failIfNoSpecifiedTests=false`。
- **集成测试环境**：`ruoyi-admin/src/test/resources/application-test.yml`（库 `fawrs_test`、Redis db 1）；种子/清理脚本 `src/test/resources/sql/`（密码统一 123456，bcrypt 哈希可用 `htpasswd -nbB u 123456` 生成，hutool 兼容 `$2y$`）。
- **测试库与 RDS 隧道无关**：集成测试固定连接 `localhost:3306/fawrs_test`；即使本机开着 `13307` 的 RDS 隧道，也不会自动使用。RDS 已执行某个 V 版本迁移，不代表本地 `fawrs_test` 已同步；遇到表或字段不存在时，应先核对并迁移本地测试库。
- **租户拦截器（PlusTenantLineHandler）**：所有未排除表都会被自动追加 tenant_id 条件——**业务表必须建 tenant_id 列**（含 sale_order_item / sale_order_salesperson 等子表，否则 INSERT 报 Unknown column）；平台级表（factory）列入 `tenant.excludes`。
- **编码全局唯一**：merchant.code / store.code 全局唯一索引（uk_merchant_code / uk_store_code），service 层用 `TenantHelper.ignore` 全局查重；条码仍是租户内唯一（uk_barcode_tenant）。
- **分页**：`PageQuery` 字段默认 null，必须用 `pageQuery.build()`（自带默认 1/10），禁止 `new Page<>(pageQuery.getPageNum(), ...)`。
- **登录日志监听器**：`UserActionListener.doLogin` 已改为 UA 空安全 + 门店端身份跳过 sys_user 登录信息更新（避免 id 撞号污染 admin 记录）。
- **跨上下文查询必须 TenantHelper.ignore**：计费/充值/平台类服务被门店端、批发商、平台（000000）、支付回调多方调用；查询即使显式带 tenant_id 条件，平台上下文操作他租户时拦截器仍会追加"登录租户"条件导致查不到——所有公共方法统一包 `TenantHelper.ignore`（BillingService/BillingParamService/PlatformTenantService 范式）。
- **计费开户防死锁**：`ensureAccount` 必须先查后插，禁止直接 INSERT 依赖唯一键冲突回退（重复 INSERT 的间隙锁 + 并发 `SELECT FOR UPDATE` 会死锁）。
- **Python heredoc 写代码文件的坑**：`python3 -c "open(...).write(...)"` 写 Java/Vue 时内容里的 `\n` 转义序列会被 Python 吃掉变成真实换行（WechatPayService 微信签名串 `A\nB\nC` 曾被破坏成物理换行）。写大文件后必须 `grep -n '\\n'` 检查；含转义的拼接代码优先用 apply_patch。
- **apply_patch 规范**：Add File 每行（含空行）必须 `+` 开头；一次 exec_command 只放一个 patch 文档；相对路径基准是 exec 的 cwd（先 cd 到对应目录）。

## 7. 管理前端（admin/ = plus-ui v5.6.2-v2.6.2，与后端版本严格对齐）

- 启动需 **Node ≥ 20.19**（本机用 `~/.nvm/versions/node/v22.22.2`）：`export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH" && cd admin && pnpm dev` → http://localhost:8088 。
- 已按本机环境调整：`vite.config.ts` 代理 target → `http://localhost:8081`；`.env.development` 端口 8088、**`VITE_APP_ENCRYPT = false`**（必须与后端 `api-decrypt.enabled=false` 一致，否则前端发密文、后端按明文反序列化报 500）。
- **版本必须对齐后端**：plus-ui 默认分支 6.0.0 登录不带 tenantId，配 5.6.2 后端会报"租户编号不能为空"；已切到 tag `v5.6.2-v2.6.2`（登录页含租户下拉）。
- admin 登录：租户选 `000000 XXX有限公司`，`admin` / `admin123`。
- **首页为产品功能介绍页**（`src/views/index.vue` 自包含重写，2026-10-02）：Hero（产品定位）+ 业务流程 5 步 + 功能模块 8 卡 + 六级组织模型 + 使用入口；各角色登录后统一落 `/index`，各自工作台经菜单进入（曾实现过按角色重定向到 dashboard，体验不佳已撤回；plus-ui 已在 main.ts 全局注册全部 element-plus 图标，模板可直接 `<Right />` 等）。

## 8. 门店端（app/ = uni-app Vue3 + TS，uni-preset-vue#vite-ts 自建）

- 背景：RuoYi-Plus-Uniapp 官方为付费闭源（ruoyi.plus 售卖），改为 `@dcloudio/uni-preset-vue#vite-ts` 自建，无 UI 框架依赖（手写 rpx 样式），页面：登录（商家/门店/店员三身份）/首页（扫码报销售 + OCR 占位）/扫码报销售（H5 手动输码兜底、resolve 即显、同码合并、uuid requestId 幂等提交）/查单（状态 tab + 日期 chip + 下拉刷新 + 加载更多）/单据详情/我的（品牌下发 + 退出）。
- M2 新增页面（2026-10-02）：`pages/sale/ocr`（拍照/相册上传 → `POST /store-api/ocr/recognize` → 草稿编辑（全字段可改+尺码快选）→ 带草稿字段 submit source=ocr）；`pages/sale/detail` 退货（部分退勾行+数量步进（上限=qty-returnedQty）/整单作废 → `POST /store-api/sale/return`，可退 0 自动隐藏入口）；`pages/org/salesperson`（营业员管理，仅 store 身份）；扫码页营业员多选（store 带出默认店员，staff 本人锁定+可追加，登录响应含 `salespersonId`）。
- 启动：`export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH" && cd app && npm install && npm run dev:h5` → http://localhost:8082 ；构建 `npm run build:h5`（产物 `dist/build/h5`）。
- **vite 代理坑**：`vite.config.ts` 代理 target 必须写 `http://127.0.0.1:8081`；写 `localhost` 在高负载本机会 IPv6 解析挂起（请求 20s+ 无响应）。微信小程序/真机调试时把 `src/api/request.ts` 的 `BASE_URL` 改为 `http://<电脑局域网IP>:8081` 并在开发者工具勾选"不校验合法域名"。
- **免登录接口双层放行**：后端有两层拦截——主 SaInterceptor（读 `application.yml` 的 `security.excludes`）+ 门店端 `StoreAuthInterceptor`（`FawrsWebConfig` 硬编码放行 `/store-api/auth/login`、`/store-api/auth/brand`）。新增免登录门店端接口必须两边都放行，否则出现 HTTP 200 + body `{code:401}`（StoreAuthInterceptor 内 `LoginHelper.getLoginUser()` 对无 token 请求抛 NotLoginException）。
- 门店端接口（clientid 头固定 `fawrsapp`）：`POST /store-api/auth/login`、`GET /store-api/auth/brand`（免登录品牌下发，平台级配置 `fawrs.brand.*`）、`GET /store-api/sale/resolve/{barcode}`（扫码即显商品快照）、`POST /store-api/sale/submit`、`GET /store-api/sale/page`、`GET /store-api/sale/{id}`。
- M2 新增接口：门店端 `POST /store-api/ocr/recognize`（multipart 上传吊牌图，原图留存 `data/upload/ocr/`、`/file/` 前缀访问）、`POST /store-api/sale/return`、`/store-api/org/salesperson/*`；admin 端 `GET /fawrs/screen/stats`（大屏，5s Redis 缓存，净件数=total_qty-returned_qty 作废除外）、`GET /fawrs/report/trend|rank|share` + `POST /fawrs/report/export`（FastExcel）、`GET /fawrs/sale/return/list|/{id}`（退货管理）。菜单 SQL：V4 退货管理 / V5 销售大屏 / V6 销售报表（挂批发业务目录，套餐+角色同步补授权）。
- 大屏页为 admin 全屏静态路由 `/fawrs/screen`（router/index.ts 注册，无 Layout）；菜单同路径动态路由被静态路由优先匹配；中国地图 GeoJSON 运行时拉取 `https://geo.datav.aliyun.com/areas_v3/bound/100000_full.json`，拉取失败自动降级为省份条形列表。工作台"销售大屏"按钮新标签打开。
- 演示账号（租户 100001）：门店 `S001`/`123456`；店员 `S001` + 王小花/`123456`；商家 `M001`/`123456`（只读视图，不可提交）。演示条码 690000000001/2（商品 KX001 测试运动鞋 ¥199）。

## 9. 计费与支付（M3，2026-10-02）

- **表（V7 SQL，script/sql/fawrs/V7__fawrs_billing.sql，fawrs/fawrs_test 均已导入）**：`tenant_account`（件数余额+version 乐观锁）、`billing_flow`（幂等键 uk(tenant_id,request_id)+balance_after 快照）、`tenant_billing_config`（单价/欠费额度/拦截开关/阈值/factory_id 代付）、`fawrs_platform_config`（平台配置，**已加 `application.yml` tenant.excludes**）、`recharge_package`（档位，tenant.excludes 同理）、`pay_order`（uk transaction_id 到账幂等）。
- **批发商端接口**（`/fawrs/billing/*`，需登录）：`GET /overview`（余额+生效参数+factoryPaid）、`GET /flows`、`GET /packages`、`POST /recharge/{packageId}`（建支付单返回 codeUrl）、`GET /pay-order/{orderNo}`（轮询）、`GET /pay-orders`、`PUT /threshold`（范围内自调）。
- **支付回调**：`POST /fawrs/pay/notify`（微信 APIv3 回调，免登录已加 security.excludes）、`POST /fawrs/pay/mock-notify`（开发期 Mock 支付成功，需登录+仅 mock provider 可用）。
- **平台总后台接口**（`/fawrs/platform/*`，PlatformGuard 仅 000000）：`POST /tenant/open`（复用 SysTenantService 开户，自动建计费账户+计费参数）、`PUT /tenant/{id}/status/{status}`、`GET /tenant/list`、`PUT /tenant/{id}/billing-params`、`POST /recharge/manual`（operator 审计）、`GET /flow/page`、`GET /pay-order/page`、`GET /ops/stats`、`GET|PUT /config[/{key}]`、`/package/*` 档位 CRUD。
- **菜单（V7）**：批发商 9009 计费充值（批发业务目录下）；平台 9100 平台运营目录（9101 租户计费/9102 充值档位/9103 支付订单/9104 计费流水/9105 运营报表/9106 平台配置中心）。
- **admin 页面**：`views/fawrs/billing/index.vue`（批发商：余额卡/套餐卡/扫码支付对话框 3s 轮询/流水/充值记录/阈值调整）；`views/fawrs/platform/`（tenantBilling/package/payOrder/flow/ops/config 6 页）；`views/fawrs/recharge/index.vue`（续费 H5，静态路由 `/fawrs/recharge` 无 Layout，需登录态，移动端卡片式+底部弹层支付）。
- **扣费挂接点**：`SaleService.submit` 前置 `assertSubmittable`（欠费拦截）+ 提交扣费 `sale:{orderId}`；`SaleReturnService` 退回 `return:{returnId}`；`RechargeService.creditPaid` 到账 `recharge:{orderNo}`；低余额 `BillingNotifyService`（afterCommit+@Async+TenantHelper.ignore，MockSms 写日志，号码取 sys_tenant.contact_phone）。
- **支付 provider**：`fawrs.pay.provider=mock|wechat|disabled`；WechatPayService 凭证（mchid/证书序列号/APIv3 密钥/私钥/平台证书）留空报 501，配置后重启生效。配置中心页可查看六域集成状态。
- **演示档位**：体验包 1000+100 件 ¥50 / 标准包 5000+800 件 ¥240 / 批量包 20000+5000 件 ¥900；计费默认单价 0.05 元/件，阈值可调范围 50~500。

## 10. ERP 对接与厂家域（M4，2026-10-02）

- **表（V8 SQL，script/sql/fawrs/V8__fawrs_erp_factory.sql，fawrs/fawrs_test 均已导入）**：`tenant_erp_config`（租户级 ERP 配置，app_secret AES 加密）、`erp_sync_log`（推送留痕：类型/单号/请求报文/retry/失败原因/ERP 单号）、`factory` 加列 `login_tenant_id`（厂家登录租户）、`factory_tenant` 关联表（uk tenant_id 一批发商最多一厂家，**已加 application.yml tenant.excludes**）、`pay_order` 加列 `payer_factory_id`。
- **demo-erp 运行**：`java -jar demo-erp/target/demo-erp-exec.jar --server.port=8090`；凭证 `fawrs-demo`/`demo-secret-dev-only`；管理口 `GET|POST /demo-erp/admin/state|fail-next|received`（故障注入/已收单核查）；三接口 form 表单提交（`/erp/product/query|sale/push|return/push`），签名算法见 `docs/ERP-API.md`（含固定测试向量）。
- **批发商 ERP 接口**（`/fawrs/erp/*`，租户登录）：`GET /config`（脱敏）、`PUT /config`、`POST /test?code=`、`GET /sync/page`、`POST /sync/re-push/{logId}`、`GET /doc`（标准接口文档下载）。异步推送：报单/退货提交后 best-effort 推送（失败不阻塞），`ErpCompensationJob` 60s 扫 7 天内 retry<5 的 pending/error 自动重推。
- **OCR ERP 优先**：OCR 识别未知条码时经 `ErpGateway` 查询租户 ERP 建档（租户配置启用→HTTP/demo 适配器；无配置→全局 demo 进程内客户端）。
- **厂家域接口**：平台 `/fawrs/platform/factory/*`（list/open[自动建厂家套餐登录租户]/link/{tenantId}[同步 tenant_billing_config.factory_id]/unlink[显式清 null]/status）；厂家 `/fawrs/factory/*`（FactoryGuard 校验厂家身份+FactoryScopeService 强制名下数据范围）：`GET /dashboard`（KPI/分省/分批发商/30 天趋势）、`GET /tenants`、`GET /screen/stats`（大屏聚合：KPI/provinceAgg/storePoints 含经纬度省市区+所属批发商/tenantTop/recentOrders）、`GET /packages`、`POST /recharge`（代付下单+payer_factory_id 留痕）、`GET /pay-order/{orderNo}`、`GET /pay-orders`。
- **菜单（V8）**：批发商 9010 ERP对接（批发业务目录）；平台 9107 厂家管理（平台运营目录）；厂家 9200 厂家中心目录（9201 全国看板/9202 关联批发商/9203 代充值/9204 厂家大屏）+套餐 900003 厂家套餐。admin 页面：`views/fawrs/erp/index.vue`、`views/fawrs/platform/factory.vue`、`views/fawrs/factory/{dashboard,tenants,recharge}.vue`、`views/fawrs/factory/screen/index.vue`（1920x1080 暗色大屏，静态路由 `/fawrs/factory/screen`，全国地图点击下钻省→市用 `areas_v3/bound/{adcode}_full.json`）。
- **工程坑（M4 沉淀）**：
  - **repackage 主产物坑**：Spring Boot 模块若被其他模块依赖（ruoyi-admin test-scope 依赖 demo-erp），spring-boot-maven-plugin repackage 必须配 `<classifier>exec</classifier>`，否则主 jar 变 BOOT-INF 胖包导致依赖方编译报 package does not exist；新模块还要显式 `<version>${spring-boot.version}</version>`（默认解析到不存在的 4.2.0-M2）。
  - **测试内嵌启动第二 Boot 应用**：@SpringBootApplication 类会触发宿主 classpath 全部自动配置——用独立 @ComponentScan Config 类（excludeFilters 排除 Application 类本身，它会被 @ComponentScan 当作 @Configuration 扫入）+@ImportAutoConfiguration 仅 Web 必需。
  - **TenantHelper.ignore 必须包 mapper 调用本身**：`selectMaps(TenantHelper.ignore(() -> new QueryWrapper...))` 只忽略了 Wrapper 构造，查询执行时 ThreadLocal 已复位，拦截器仍按登录租户追加条件（厂家跨租户查不到数据的根因）。
  - **selectMaps 日期列**：MySQL DATE 经 selectMaps 返回 `java.sql.Date` 不是 LocalDate，强转 CCE——用 `LocalDate.parse(row.get("x").toString())`。
  - **MyBatis-Plus updateById 忽略 null 字段**：解除关联清 factory_id 需显式 `LambdaUpdateWrapper.set(field, null)` 且包 TenantHelper.ignore。
- **演示厂家**：飞跃鞋业（fadmin/123456，登录租户 814714，已关联 100001）；demo-erp 商品 ERP000000001-3；门店演示数据含省市区/经纬度（dev_seed.sql 已补，S001 杭州西湖区/S901 南京鼓楼区）。

## 11. 通知与小程序代发（M5，2026-10-02）

- **表（V9 notify + V10 wechatopen，script/sql/fawrs/ 下，fawrs/fawrs_test 均已导入）**：`notify_log`（场景 low_balance/recharge_success/arrears、通道 wechat_mp/aliyun_sms、触达对象、模板码、参数 JSON、状态、失败原因、重发次数）、`tenant_notify`（uk tenant_id，notify_openid/notify_phone）、`tenant_brand`（uk tenant_id，品牌名/logo/主题色）、`wechat_open_authorizer`（uk tenant_id，appid+token AES 加密+授权时间/状态）、`wechat_open_release`（发布流水线：template_id/draft_id/version/status draft→auditing→released|rejected/ext_json/audit_id/reject_reason/release_time）。
- **通知接口**：批发商 `/fawrs/notify/*`（page 本租户记录/receiver 查看/resend/{logId} 失败重发）；平台 `/fawrs/platform/notify/*`（page 跨租户筛选/receiver/{tenantId} GET|PUT 配置接收人/resend）。**接收人字段名是 notifyOpenid/notifyPhone**（body 传 openid/phone 会静默存 NULL）。触发点：BillingNotifyService（balance<0→arrears、0≤balance≤阈值→low_balance，registerAfterCommit 兼容无事务）、RechargeService.creditPaid 与 PlatformTenantService.manualRecharge（recharge_success）。投递：tenant_notify 优先，短信回退 sys_tenant.contact_phone，皆无记失败留痕（补配后重发，重发重新解析当前触达对象）。
- **通道适配器**：`fawrs.integration.mp.provider=mock|wechat`、`fawrs.integration.sms.provider=mock|aliyun`；真实适配器（WechatMpPlatformService access_token Redis 缓存 / AliyunSmsService ACS-HMAC-SHA1 签名）凭证留空报 501，dev 默认 mock（写日志即成功）。
- **代发接口**（平台 `/fawrs/platform/wechatopen/*`）：brand/{tenantId} GET|PUT、preauth/{tenantId}（mock:// 链接+Redis 预授权码 30min）、mock-authorize/{tenantId}（body `{"preAuthCode":"..."}` 必传，先取预授权链接）、authorizer/{tenantId}（脱敏）、unbind、ext-json/{tenantId}、release/commit|submit-audit|publish|reject|current|history。微信回调 `/fawrs/wechatopen/notify`（ticket/unauthorized 事件，**已加 application.yml security.excludes** 免登录）。AES 密钥 dev 默认 `fawrs-wxop-devkey`（16 字节归一化），生产经 .env 覆盖。
- **品牌下发**：`GET /store-api/auth/brand?tenantId=` 免登录（租户品牌优先、回退平台 fawrs.brand）；门店端 `app/src/ext.ts`（代发 ext.json 注入位，H5 支持 `?tenant=100001` query 覆盖写 storage）+ `src/store/brand.ts`（loadBrand 缓存 + CSS 变量 --brand-color 注入，登录/首页/我的三页消费）。
- **菜单（V9/V10）**：平台 9108 通知管理、9110 小程序代发（平台运营目录）；批发商 9011 通知记录（批发业务目录）；套餐与角色已授权。admin 页面：`views/fawrs/platform/notify.vue`（发送记录+接收人配置 tabs）、`views/fawrs/notify/index.vue`（接收人横幅只读+记录）、`views/fawrs/platform/wechatopen.vue`（租户选择+品牌配置+授权托管+发布流水线 steps+历史+ext.json 预览）。
- **运维（5.6）**：`deploy/`（backup.sh mysqldump+上传目录 14 天保留 / fawrs-server.service / nginx.conf 单域名分路径 /prod-api /store-api /fawrs /file / .env.example 全配置位 / log-alert.sh ERROR 增量 webhook / perf-test.py 轻压测含 code=200 断言）；`docs/DEPLOY.md`（可复现上线手册）、`docs/DATA-DICTIONARY.md`（27 业务表）、`docs/API.md`（26 控制器 110 接口+免登录清单）、`docs/PERF-REPORT.md`（开发机基线）、`docs/APP-PACKAGE.md`（App 出包预留）。
- **工程坑（M5 沉淀）**：
  - **打包后端口回默认**：application.yml server.port=8080，本地 8081 靠 `--server.port=8081` 启动参数覆盖；重启服务时漏带参数会起到 8080（admin vite 代理 8081 全挂）。
  - **压测脚本 token 挤出**：sa-token 同账号并发登录有上限，100 次登录压测会把先签发的 token 挤掉（后续请求 401）——登录压测先跑，业务压测 token 之后签发，且压测必须断言 code=200 否则量在测 401。
  - **Notify mock 授权状态机**：mock-authorize 必须带有效 preAuthCode（先 POST preauth 取链接），空 body 直接 400——状态机强制「预授权→扫码→回调」顺序，不可跳步。
- **演示数据（M5）**：租户 100001 品牌「潮流鞋仓 #409EFF」+ Mock 授权 wxMOCK1000017D5F1A + v1.0.0 released（UI 全流程）；租户 100002 品牌「批发商B云店 #67C23A」+ Mock 授权 wxMOCK1000027A6E39 + v1.0.0 released（API 全流程）；notify_log 充值成功双通道记录 3 条；接收人 100001（oMOCK_openid_100001/13800000001）。fawrs-sale-clean.sql 已含 6 张新表清理。

## 12. OEM 贴牌与授权（M6，2026-10-02）

- **品牌包**：`deploy/brand.example.env`（5 键 BRAND_NAME/COPYRIGHT/APP_NAME/PLATFORM_NAME/SERVICE_PHONE/FAVICON，**值必须双引号包裹**）；`deploy/brand-pack.sh <brand.env> [out]`（VITE_* 以**进程环境变量**注入构建覆盖 admin/.env 文件——Vite 优先级：进程 env > .env；node<20 自动切 nvm v22；产物 dist + server-brand.env + app-manifest.snippet.json + MANIFEST.txt）；`deploy/brand-check.sh <dist> <brand.env>`（标题/版权含品牌名 + 无博翔/RuoYi 残留断言）。源码侧品牌位：admin `.env.*` VITE_APP_LOGO_TITLE、`views/index.vue` hero 与 `views/fawrs/screen/index.vue` 标题用 `import.meta.env.VITE_APP_TITLE`、`AuthController` SSE 欢迎语用 `SpringUtils.getApplicationName()`（即 `--spring.application.name` 可贴牌）。
- **OEM 种子**：`deploy/gen-oem-seed.sh`（临时库 fawrs_oem_build 导 ry_vue_5.X.sql + V1-V10 版本序 + `script/sql/fawrs/oem_clean.sql` → mysqldump → `script/sql/fawrs/fawrs-oem-seed.sql`，防手工漂移）；裁剪清单见 oem_clean.sql 头注释（去个人化/演示部门 101-109/演示用户角色 3,4/sys_post/菜单 4,5/V2 演示批发商体系 900001,900002/V3 演示租户字典配置副本/test_demo/test_tree/sys_notice）。种子库基准：49 表/1 租户/1 用户/144 菜单/套餐 900001+900003/16 平台配置/0 订单。
- **授权**：`org.dromara.fawrs.license` 包（fawrs-business）。配置 `fawrs.license.*`（application.yml 段，默认关）：enabled/file/public-key/on-invalid=readonly|exit/recheck-seconds。许可格式 `base64url(payloadJson).base64url(RSA-SHA256签名)` 无填充；payload：issuer/machineCodes[]/expiresAt/tenantLimit(-1 不限)/issuedAt/note。机器指纹 `sha256(macHex|hostname)`（MachineFingerprint 候选列表，与 `deploy/machine-fingerprint.sh` 严格同算法）。行为：启动 LicenseRunner 校验（exit 策略拒绝启动）；运行期 @Scheduled 复检；无效时 LicenseReadonlyInterceptor 拦截**非 GET 且非 /auth、/store-api/auth 前缀**请求 → 403「系统授权已过期或超出许可范围」；批发商计数按 sys_tenant package_id=900001（TenantHelper.ignore 包 mapper）。工具：`deploy/license-gen.sh keygen|sign`（openssl RSA2048，sign 参数 --issuer/--expires/--tenant-limit/--machines/--note）、`deploy/machine-fingerprint.sh`。
- **手册四册**：`docs/OEM-INSTALL.md`（安装）/`OEM-UPGRADE.md`（升级）/`OEM-OPERATION.md`（运营）/`OEM-BRANDING.md`（品牌更换+授权机制）。
- **工程坑（M6 沉淀）**：
  - **数据源覆盖键**：命令行/env 覆盖数据源 URL 必须用 `spring.datasource.dynamic.datasource.master.url`（dynamic-datasource 挂在 spring.datasource 下），写成 `spring.dynamic.*` 不报错但**静默连默认库**——演练租户曾因此写进 dev 库（sys_tenant 逻辑删 del_flag=1 且不级联 user/role/dept/dict/config，需逐表物理清）。
  - **.env 宽松绑定机制**：Spring 环境变量直接宽松绑定到属性（`FAWRS_BRAND_PLATFORM_NAME`→`fawrs.brand.platform-name`、`SPRING_DATASOURCE_DYNAMIC_DATASOURCE_MASTER_URL`→数据源 url），无需 yml 占位符——`.env.example` 已按此重写（旧版 FAWRS_DB_URL 等键是虚构的，application-prod.yml 从不消费）；fawrs-server.service 用 `EnvironmentFile=-/opt/fawrs/.env` 加载。
  - **Vite env 优先级**：进程环境变量 > .env 文件（brand-pack 注入原理）；改 .env 后 vite dev 必须重启才生效。
  - **zsh 变量不分词**：`$M $C -e` 会把 `$C` 整体当一个参数（mysql 报 Unknown database）——用数组或写全。
  - **exec 后台 & 必死**：`cmd > log &` 在 exec 退出后进程被杀；长跑服务一律 exec session 前台 tee。
- **演练环境（/tmp/fawrs-oem-drill，可复现）**：库 fawrs_oem_drill（fawrs-oem-seed.sql 导入）；实例 8084（dev profile + redis db=3 + `--spring.datasource.dynamic.datasource.master.url=...fawrs_oem_drill...` + 品牌/许可覆盖，公钥由 keys/license-private.pem 派生 `openssl rsa -pubout -outform DER | base64`）；账号 000000→admin/admin123、876527→drilladmin/123456、门店 S100/123456（条码 6910000000017）；演练证据：有效许可报单 SO202610021747377969、欠费 Mock 短信+demo-ERP 推送、过期只读 403、换有效许可恢复。

## 13. 凭证真实化与第三方平台（M7，2026-10-02）

- **新配置键**（`fawrs.integration.mp.wechat.*`，.env.example 已同步）：`authRedirectUri`（第三方平台授权回跳，指向 /fawrs/wechatopen/landing 公网地址）、`oauthRedirectUri`（公众号网页授权回跳，指向 /fawrs/mp/oauth/callback）、`apiBase`（微信 API 端点覆盖，**仅联调/演练**指本地桩；生产留空默认 https://api.weixin.qq.com）。
- **WXBizMsgCrypt**（`wechatopen/service/WXBizMsgCrypt.java`）：微信消息加解密纯函数类，官方测试向量守护（`fawrs-business` 模块 `WXBizMsgCryptTest` 8 用例：官方固定值确定性加密/解密/验签拒绝/AppId 尾校验/43 位密钥）。算法要点：key=Base64(aesKey+"=")、IV=key 前 16 字节、PKCS7 块长 32、明文 random16+len(4B 网络序)+msg+appId、签名 SHA1(sort 四元组)。
- **真实通道组件**：`WechatOpenApiClient`（component_token Redis 110min+定时复检/pre_auth_code/query_auth/authorizer_token 刷新）、`WechatOpenService` 真实分支（preAuthUrl/bindByAuthCode/@Scheduled 双巡检）、`MpOauthService`（snsapi_base openid 收集，state 10min 一次性）。notify 回调双模：mock=明文 JSON / wechat=加密 XML（验签参数 msg_signature/timestamp/nonce）。
- **免登录白名单新增**（application.yml security.excludes）：`/fawrs/wechatopen/landing`、`/fawrs/mp/oauth/callback`、`/fawrs/mp/oauth/mock-callback`。
- **通道核查**：`GET /fawrs/platform/integration/check[?phone=]`（平台权限）+ `deploy/channel-check.py`（五通道 OK/501/SKIP/FAIL+原因，FAIL 退出码 1）。真实适配器各有 `checkLiveness()`（支付查 v3 证书/公众号取 token/短信可选实发/OCR 取 token）。
- **工程坑（M7 沉淀）**：
  - **租户 Redis 键前缀（重大）**：`TenantKeyPrefixHandler` 会按当前登录租户给 Redis 键加 `<tenantId>:` 前缀——匿名微信回调写入的平台级键，在平台管理员（000000）请求里读成 `000000:` 前缀**静默 miss**（M5 未暴露因读写同在管理员上下文）。**平台级键必须带 `global:` 前缀豁免**（GlobalConstants.GLOBAL_REDIS_KEY 机制）：微信 ticket/component_token/preauth/mp access_token/oauth state 已全部改 `global:`。排查法：`redis-cli monitor` 直接看实际键名。
  - **GlobalExceptionHandler 只透传 ServiceException 消息**：普通 RuntimeException 一律「系统异常」——需要消息透出给调用方的异常必须包/抛 ServiceException。
  - **多 Spring 测试上下文共 Redis**：@SpringBootTest(properties=...) 派生新上下文共享本机 Redis，注意测试后清理自建键（@AfterAll deleteObject）。
  - **演练桩模式**：`@SpringBootTest(properties)` 值必须是编译期常量；动态端口桩（JDK HttpServer）用 static 块启动 + `System.setProperty` + 注解里 `${prop:default}` 占位解析。
  - **后台进程必死（复发）**：`( cmd & )` 子 shell 脱离也保不住；长跑服务一律 exec session 前台 tee。
  - **打死进程再起不来先看日志**：旧 JVM 的 shutdown hook 在 jar 被 maven 重打包删除后会 ClassNotFoundException（无害但刷屏）。
- **演练工具**：`deploy/mock-wechat-api.py`（本地微信 API 桩：第三方平台四接口+公众号 token+网页授权，8099）、`deploy/wx-ticket-push.py`（openssl 实现 WXBizMsgCrypt 加密推送，验 Java 解密互通）、`deploy/channel-check.py`。演练实录与复跑步骤：`docs/GO-LIVE-CHECKLIST.md`；凭证申请/配置键/坑：`docs/CREDENTIALS.md`。
- **8084 演练实例当前配置**（可复现）：provider=wechat + 官方测试向量四件套 + api-base=127.0.0.1:8099（桩）+ 两个 redirect-uri 本机地址 + redis db=3；授权方 wxMOCKAPIAPP1 已绑定租户 876527，openid oMOCKAPI_openid_1 已回写。

## 14. 真实 ERP 厂商接入（M8，2026-10-02）

- **管家婆（gjp）适配器**：`integration/erp/GjpSignUtil`（MD5 大写 hex：标量参数 key 升序无分隔拼接、前后包 appSecret；数组不参与签名）+ `GjpErpClient`（JSON body，标量一律 JSON 字符串；响应 {success,errorCode,errorDesc,result}；`GJP-404`→null 对齐 40401 转 OCR 建档语义）。契约与字段映射：`docs/ERP-GJP-MAPPING.md`（§6 待真实账号确认清单）；接入速查：ERP-API.md §7。
- **demo-erp 第二报文形态**：`--spring.profiles.active=gjp` 启动即管家婆形态（`/gjp/api/product/get|saleorder/create|returnorder/create` + MD5 验签过滤器，请求体可重复读包装；内置凭证 `gjp-demo`/`gjp-secret-dev-only`，管理口共用）；默认不带 profile 仍 demo 形态，两形态互不影响。
- **租户切换**：erp_type 新增 `gjp`（ErpConfigService 校验同 http；appSecret AES 加密不变）；admin「ERP 对接」下拉：通用 HTTP JSON/管家婆/Demo 演示厂商 + 用友/金蝶「规划中」disabled（预留 erp_type `yonyou`/`kingdee`）。ErpGateway 仅加一个 gjp 分支，门面与业务零改动。
- **联调底座**：demo-erp gjp@8091 已起（exec session）；沙箱留证 `/tmp/m8-gjp-sandbox-evidence.log`（三接口全链路 + sync_log 回写 GJP-S-/GJP-R- 单号）；留证后租户 100001 配置已恢复 http@8090。
- **测试**：`GjpSignUtilTest`（6，固定向量 python 交叉验证）+ `ErpGjpContractTest`（6，内嵌 demo-erp gjp profile：直连契约+门面解析+业务全链路）；全量回归 110 绿（fawrs-business 36 + demo-erp 5 + ruoyi-admin 69）。
- **工程坑（M8 沉淀）**：过滤器验签 JSON body 必须自实现可重复读 RequestWrapper（ContentCachingRequestWrapper 在过滤器阶段读不到）；签名范围只含标量字段并在文档写死（数组重序列化 key 序不可控，跨端互验会翻车）；全量回归命令 `mvn -P dev test -DskipTests=false`（根 pom `<skipTests>true</skipTests>`，漏 `-DskipTests=false` 静默全 skip）。

## 15. 用友/金蝶适配器（M8-8.4，2026-10-03）

- **五适配器谱系**（同租户配置切换，门面/业务零改动）：`demo` 进程内演示 / `http` 表单+HMAC-SHA256 / `gjp` JSON+MD5 签名（标量串）/ `yonyou` **token 两阶段**（appId/appSecret 换 access_token 缓存复用，40103 自动重取重试一次）/ `kingdee` **会话登录**（换 sessionId，kdservice-sessionid 头，40100 自动重登录重试一次，嵌套 Result/ResponseStatus 包络 + FEntity 明细）。契约文档：ERP-GJP/YONYOU/KINGDEE-MAPPING.md 三册 + ERP-API.md §7-9 备忘。
- **demo-erp 四形态**（同 jar 按 profile 切换，管理口共用）：默认 demo 表单形态 / `gjp` / `yonyou` / `kingdee`；本地联调底座 8090(demo)/8091(gjp)/8092(yonyou)/8093(kingdee)。凭证：fawrs-demo、gjp-demo、yonyou-demo、kingdee-demo（*-secret-dev-only）。管理口新增 `POST /demo-erp/admin/revoke-auth?type=yonyou|kingdee`（吊销令牌/会话，演练客户端自动重取），/state 暴露 yonyouTokenIssues/kingdeeLogins 计数。
- **ErpConfigService 类型校验重构**：TYPES Map（demo/http/gjp/yonyou/kingdee → 显示名）统一驱动类型校验与报错文案，新增厂商只加一行 + ErpGateway 一个分支。
- **沙箱留证** `/tmp/m8-yy-kd-sandbox-evidence.log`：8081 + 8092/8093，租户 100001 先后配 yonyou/kingdee，三接口全链路（YY-S-/YY-R-、KD-S-/KD-R- 回写，ERP 侧 details/FEntity 报文留痕），恢复 http@8090 复测通过。
- **测试**：ErpYonyouContractTest / ErpKingdeeContractTest 各 6（直连契约含 token/会话缓存计数断言与吊销自动重取 + 门面解析 + 业务全链路 + 故障重推）；全量回归 122 绿（fawrs-business 36 + demo-erp 5 + ruoyi-admin 81）。
- **工程坑（8.4 沉淀）**：JSON 数字金额经 Jackson readTree 解析丢 scale（329.00→329.0），断言金额用 `BigDecimal.compareTo` 不用 equals（GJP 形态不受影响因标量全字符串——签名场景必须字符串，token/会话场景数字无碍）。

## 16. 组织模型重构：租户中性化→企业（M11-11.0，2026-10-07）

- **B 方案（PRD §18.1）**：租户层无业务身份命名，界面显示名统一「企业」（添加租户=添加企业）；厂家/批发商/代理商/员工=子账号角色标签（11.1 实现）；商家/门店/店员保留业务实体层。
- **V11 迁移**（`server/script/sql/fawrs/V11__fawrs_enterprise_refactor.sql`，dev/test 两库均已执行）：企业管理改名（菜单 6/121/122/1606-1615）、批发业务→企业业务、企业标准套餐/企业管理员、删厂家域菜单（9107+9200-9204）与厂家套餐 900003、drop factory/factory_tenant 表、drop factory_id/payer_factory_id 列。
- **厂家域（M4）已删除**：`fawrs.factory` 包、PlatformFactoryController/Service、admin `views/fawrs/factory/`+`platform/factory.vue`+`api/fawrs/factory.ts`+路由 `/fawrs/factory/screen`；看板大屏复用 M2 企业大屏（9007 销售大屏）。存量流水展示保留 `recharge_factory` 常量与「厂家代充/代付」label。
- **dev 库变更**：飞跃鞋业演示厂家（814714/fadmin）物理清除；100001/100002 改名测试企业A/B（登录账号 csa/123456 不变）；角色 900001/900002=企业管理员。
- **工程坑**：`deploy/gen-oem-seed.sh` 按连续版本号循环、遇缺口 break——迁移编号**不得跳号**（本次 V12 因 V11 缺口丢失，改定 V11；活码域五表顺延 V12）。OEM 种子由脚本重生成，禁止手改。
- **账号速查（新模型）**：平台 000000 admin/admin123；企业A 100001 csa/123456；企业B 100002 csb/123456；门店 S001/123456（企业A）S901/123456（企业B）；厂家账号体系已删除。
- **回归排障补记（10-07 晚）**：`PlatformTenantService.tenantList` 原「排除厂家登录租户」逻辑查已 drop 的 factory 表→列表 500（开户集成测试断言失败的根因）→ 已删除该逻辑及孤儿 `org.domain.Factory`/`FactoryMapper`（JDK 的 DocumentBuilderFactory/KeyFactory/CertificateFactory 同名类不受影响）；ERP 契约测试报 8080 冲突=10-05 启动的旧 jar 残留进程占用默认端口（已杀，重启务必带 `--server.port=8081`）；`LicenseIntegrationTest.overLimitThenRecover` 原写死 limit=10，fawrs_test 随 openTenant 用例累积 50+ 租户后必然 OVER_LIMIT→改动态计数（limit=当前企业数-1 触发超限、=当前数恢复有效），fawrs_test 的 50+ 残留测试租户暂无危害（计数类断言已免疫），如需清污重建按 V1-V11+种子重导。**全量回归 119 绿**（fawrs-business 36 + demo-erp 5 + ruoyi-admin 78）；8081 已换新 jar，六身份冒烟通过（平台/企业A/企业B/门店S001+S901/商家M001+M901/店员staff），菜单库查无厂家/批发残留。

## 17. 子账号与数据范围（M11-11.1，2026-10-07）

- **模型**：角色定功能（框架角色-菜单，企业自建，操作者菜单边界=套餐边界天然防越套餐）、用户定数据（用户级授权表）。三种业务账号（企业管理员/商家老板/门店店长）创建即范围内最大权限、可见性靠租户拦截器+FK 天然自洽；代理商/加盟商/批发商/员工=租户内 sys_user 子账号。**不用部门树镜像业务层级**（双数据源漂移=越权温床）。
- **表（V12）**：`user_merchant_scope`/`user_store_scope`（uk(user_id,merchant_id/store_id)，租户拦截器管理）。语义：可见=授权商家全量 ∪ 授权门店；可见商家集=授权商家 ∪ 授权门店所属商家；**空集=什么都看不到（空≠全部）**；「全部」不落表，由用户任一角色 data_scope=1 判定（企业管理员角色天然满足）。
- **核心代码**：`fawrs.scope` 包（UserScope/UserScopeService/两实体两 mapper）。UserScopeService.current()→of(userId)：角色查 SysRoleMapper.selectRolesByUserId。过滤助手：applyMerchantQuery（商家表）、applyStoreQuery（Lambda/QueryWrapper 双版：merchant IN 集 OR store IN 集，空集→1=0）、storeScopeSql（inSql 片段，退货单按原单归属过滤）、checkStoreVisible/checkMerchantVisible（详情 403）、replaceScopes/grantMerchant/removeBy*（级联）。
- **接入点**：MerchantService/StoreService（list+详情+编辑/停用/重置全链 403）、SalespersonController（闸在控制器，服务与门店端共用）、SaleService.pageForAdmin+detail(user==null 分支)、SaleReturnService（inSql 子查询）、ReportService（ordersInRange 漏斗+trend/storeRank/export 三处直查）、ScreenService（**缓存键=CACHE_KEY+tenantId+":"+userId**，storeMap filter storeVisible，私有方法签名带 scope 传参）、WorkbenchService（规模计数同样按范围）。ProductController 商品为租户级主数据不过滤。
- **功能权限落闸**：企业侧控制器 @SaCheckPermission 页级 perms（merchant/store/sale/return/report/screen/workbench/product/billing/erp/notify/subuser）；无菜单→SaToken 403「没有访问权限，请联系管理员授权」。fawrs 页面无按钮级菜单，粒度=页面。
- **子账号 API**（`/fawrs/subuser/*`，@SaCheckPermission("fawrs:subuser:list")）：page（角色名/范围摘要/adminRole 标记）、detail（编辑回显 roleIds/merchantIds/storeIds）、create（userName 租户内唯一校验走框架 checkUserNameUnique+租户拦截器；挂企业默认部门 parent_id=0；同事务 insertUser+replaceScopes）、edit（基本信息+角色+范围；admin 角色用户禁改角色）、status/password/delete（delete 级联清 scope；admin 角色用户保护；不能删自己）、role-options（含 dataScope 供前端提示）、scope-tree（正常状态商家→门店两级，id 前缀 m/s）。校验：roleIds⊆本企业角色（租户拦截器+存在性）、授权商家/门店存在性。
- **前端**：`views/fawrs/subuser/index.vue`+`api/fawrs/subuser.ts`。树勾选 el-tree node-key=id（'m'+merchantId/'s'+storeId）；提交时过滤「父商家已全选」的冗余门店；回显同理（全选商家 m-key + 单独门店 s-key）；角色含 dataScope=1 时隐藏树并提示「全部数据」；主管理员行只显示「主管理员」tag 无操作按钮。
- **菜单/套餐**：9012 子账号管理（企业业务目录，fawrs:subuser:list）；套餐 900001 去掉 100 用户管理（统一子账号页建人，避免「框架页建人没数据范围」陷阱）、加 9012+角色按钮 1008-1012（角色管理页面可用了，V2 起只给了页面没给按钮）。
- **演示子账号**：企业A agent01/123456（角色「代理商」菜单=工作台/商家/门店/销售查询，scope=M001）。
- **测试**：fawrs-business `UserScopeTest`（5 例：全量/空集/商家级/门店级/混合+SQL 片段）；ruoyi-admin `SubUserIntegrationTest`（8 例，种子 fawrs-subuser-seed.sql=双组织+受限角色 900101，清理含 itag% 用户与 scope 表）；回归 132 绿。
- **坑**：① UserScope 静态工厂不能命名 `all()`（与 record 组件访问器冲突）→ `unrestricted()`；② `isEmpty()` 必须 `!all && 双空`（全量 scope 两集本就空）；③ TableDataInfo.build(Page<T>) 泛型锁定行类型，组装 Map 行需手工 setTotal/setRows；④ 大屏 5s 缓存键必须带 userId（否则子账号看到别人范围的缓存）。

## 18. 平台子账号与代理商（M11-11.1b，2026-10-08）

- **模型**：与 11.1 同构向上复用一层——平台租户 000000 内建子账号，角色定功能（平台菜单 9100-9110）+用户定数据（`user_tenant_scope` 企业授权表）；空集=看不到任何企业；「全部」由角色 data_scope=1 判定不落表。平台代理商**允许开户**：`assertCanOpen` 配额校验（名下企业数=授权行数达 tenant_quota 拦截）+开户成功自动授权占 1 格。
- **表（V13）**：`user_tenant_scope`（uk(user_id,scoped_tenant_id)，行属主=000000）、`platform_user_ext`（user_id pk，tenant_quota：-1 不限/缺省 0 不可开）。菜单 9109 平台子账号（fawrs:platform:subuser）。
- **核心代码**：`fawrs.scope` 包 TenantScope/PlatformScopeService（**关键豁免：非平台上下文 current() 返回 unrestricted**，共享服务被租户侧调用天然安全）+ `fawrs.platform.subuser`（Controller/Service）。建人复用 SysUserService；roleIds⊆平台角色+拒分配超管角色（SUPER_ADMIN_ID=1）；superadmin 角色用户受保护；tenant-options 跨租户 TenantHelper.ignore。
- **平台域接入点**：PlatformTenantService（tenantList/openTenant/changeStatus/manualRecharge/flowPage/payOrderPage/opsStats 全过滤或校验；聚合 selectMaps 用 QueryWrapper 版 applyTenantQuery）；PlatformTenantController billing-params 越权 403+方法级 perms；NotifyService（page/resend/receiver）；PlatformWechatOpenController 13 端点 checkTenant；5 控制器类级闸（config/package/integration→config、notify→notify、wechatopen→wechatopen）。
- **前端**：`views/fawrs/platform/subuser.vue`+`api/fawrs/platformSubuser.ts`（企业多选 filterable、配额 el-input-number、全量角色提示范围=全部）。
- **演示账号**：平台 000000 pagent01/123456（角色「平台代理商」菜单=9100/9101/9103/9104，scope=100001，quota=2）。
- **开户数量限制四机制辨析**：① 厂家代充值=资金流（11.0 已删）；② 框架 `sys_tenant.account_count`=企业内账号名额（当前全 -1）；③ OEM 许可 tenantLimit=整部署企业总数上限；④ 11.1b tenant_quota=代理商个人名下企业数上限。
- **语义坑**：edit 传 tenantIds=null=不改动授权（曾误清空）；roleIds 同理。
- **回归排障（重大）**：全量跑 crudRoundTrip 偶发 500（单跑必过）——用 innodb_trx+innodb_lock_waits+`SHOW ENGINE INNODB STATUS` 看门狗（/tmp/fawrs-lockwatch*.sh）定位：框架 `SysUserServiceImpl.insertUserRole` 的 **delete（Spring 事务连接 A）+ insertBatch（Db.saveBatch 独立批会话连接 B）对同一行跨连接自锁**——批插 dup-check 需 S 锁等 A 的 delete 标记，A 又在等本线程的 B，锁等 50s 超时。两服务（SubUserService/PlatformSubUserService）edit 的角色重绑改为模板单插 `rebindRoles`（同连接免疫）。**bigint 在 InnoDB 物理记录里符号位翻转**（存值=原值^0x8000000000000000），看 hex 记录别误判。
- **测试**：TenantScopeTest 5 单测 + PlatformSubUserIntegrationTest 7 集成（种子 fawrs-platform-subuser-seed.sql=企业A/B+平台受限角色 900201 菜单 9100/9101/9103/9104，清理含 itpag% 用户、itp企业% 开户联动数据 user/role/dept/dict/config/billing 全链）；**全量回归 144 绿**（fawrs-business 46+demo-erp 5+ruoyi-admin 93）；OEM 种子重生成（V13 入序列，9109 菜单验证）。

## 19. 活码域建模（M11-11.2，2026-10-08）

- **V14 六表**（`V14__fawrs_qrcode.sql`，dev/test 已执行，均带 tenant_id 走租户拦截器）：`qrcode_activity`/`qrcode_batch`/`qrcode_unique_code`/`qrcode_scan_log`/`qrcode_claim_log`/`qrcode_secret`。
- **关键设计**：① `unique_value` 全表 uk；V27 起改为 `SY+全局序号`，不再使用“条码+顺序号”，详见 §31。`seq_num` 保存全局序号，`seq_len` 保存展示位数。② 状态机终版无「待上报」：`0 未上报`（上报前可重复扫码只记录）→`1 已上报`→`2 已领奖`；取消/作废/退货回滚 0。③ 防重领取不用 MySQL 5.7 生成列（引用自增列受限），改 `success_uk` **应用层防重键**：成功=唯一值、失败=F+随机串，uk 兜底「同码成功态仅一条」，失败可多条留痕。④ 活动规则落列：reward_rule JSON（fixed amountFen / random minFen~maxFen）+ per_user_limit + budget_limit/used_fen（预算占用）+ merchant_scope CSV（空=全部）+ trace_config JSON。
- **密钥**：`QrcodeSecretService`（ensure 幂等+uk(tenant_id) 并发兜底重读/secretOf/rotate version+1）；AES 复用 hutool 模式，加密密钥配置组 `fawrs.integration.qrcode.secret-key`（16 字节 dev 默认 `fawrs-qrc-devkey`，生产环境变量覆盖）；落库密文 255 位。
- **测试**：`QrcodeSchemaIntegrationTest` 4 例——TenantHelper.dynamic 三表租户隔离、跨租户同值 uk 冲突、claim 成功 uk+失败多条、密钥生命周期（幂等/密文不含明文/轮换换值 version+1/B 不可见）；**全量回归 148 绿**（46+5+97）；OEM 种子重生成（V14 入序列）。

## 20. 活码 Excel 导入生成（M11-11.3，2026-10-08）

- **V15 菜单**：9013 活码营销（企业业务目录，fawrs:qrcode:list；套餐 900001+存量角色 900001/900002 已同步）。
- **API**（`/fawrs/qrcode/*`，类级 @SaCheckPermission）：activity page/detail/create/edit/status(1启用/2停用/3结束)/delete（仅草稿无码）；batch page/import（multipart file+activityId）/{id}/qrcode.zip（QR PNG 300x300 打包）/{id}/export（码值 Excel）。
- **生成规则**：序号=该条码已生成 max(seq_num)+1 续排（导入内内存游标，同窗多行同条码正确）；formatSeq 补零定长、**超位自然扩位**（9999→10000）；行级校验失败记批次 fail_detail（行号+原因）不阻断合法行；唯一值全表 uk 兜底并发导入（冲突→友好提示重试）。
- **防伪 sign**：`QrcodeSignService`——sign=HMAC-SHA256(uniqueValue+activityId, 企业密钥) 前 16 hex；QR 内容=`{fawrs.integration.qrcode.claim-base-url}?c=值&s=sign`（生产把 claim-base-url 指向企业领奖 H5 域名）；常量时间比较防时序侧信道；导入即 ensureSecret 建钥。
- **活动状态机**：0草稿→1启用（强校验时间窗完整+规则合法）⇄2停用→3终态（不可回转）；编辑禁终态；删除仅草稿且无码。红包规则 JSON：fixed(amountFen)/random(minFen~maxFen)，前端元↔分换算。
- **前端**：`views/fawrs/qrcode/index.vue`+`api/fawrs/qrcode.ts`；下载走 `proxy.download`（带 token，zip/xlsx 皆可）。
- **依赖**：zxing 3.5.3（core+javase，根 pom 管理）；fastexcel 注解包 `cn.idev.excel.annotation`。
- **dev 演示**：企业A 活动「夏季扫码领红包」（启用，2026 全年窗，固定 1 元）+批次 B202610+唯一码 6900000000010001-0003（未上报）。
- **测试**：QrcodeCodecTest 4（固定向量 461b934cabb9b229=HMAC("6900000000010001"+"100", "test-secret-1234")前16）+ QrcodeImportIntegrationTest 6；**全量回归 158 绿**（50+5+103）。
- **坑**：框架 Jackson LocalDateTime 格式 `yyyy-MM-dd HH:mm:ss`（ISO-T 反序列化失败 400）。
- **冒烟留证（8081 新 jar）**：活动分页含演示活动（启用）；agent01 无菜单 403；手工 xlsx 导入批次 B202611冒烟 2/2 成功（条码 690000000001 续排 0004/0005、新码 690000000009 从 0001）；QR zip 3 条目 PNG 签名正确；码值导出含新码。手工造 xlsx 注意 POI 按根 rels 的 `officeDocument` Type 找主文档（缺 docProps/core.xml 或 Type 写 workbook 都报 no core document found）。

## 21. 活码扫码上报（M11-11.4，2026-10-08）

- **V16 表**（`V16__fawrs_qrcode_report.sql`，dev/test 已执行）：`sale_order_qrcode` 销售单-活码关联（order_id/item_id/code_id/unique_value 冗余；**无 uk**——码回滚后可随新单再上报，每次各留一行历史；idx order/item/code）。
- **扫码分流**：`POST /store-api/sale/scan {content}` → `QrcodeScanService`：含 c/s 参数判活码（`param()` 解析 query，兼容裸 `c=..&s=..` 串）→ 租户上下文查码 → **码属企业密钥验签**（码不存在与签名非法统一「无法验证的二维码，谨防假冒」，不泄露码存在性）→ 状态闸（已领奖「谨防假冒/重复使用」/已上报「已上报过销售（单号XX）」）→ `scan_log` 留痕（scene=store_report，normal/abnormal+原因，scanner 身份+IP/UA）→ 按码的条码走 `ProductService.findByBarcode` 快照 + `qrcode{uniqueValue,activityId}` 回参。普通条码直通同快照（与 /resolve 等价，/resolve 保留兼容）。
- **状态流转**：`QrcodeReportService`——`bindAndFlip` 随 `SaleService.submit` 同事务：merged items 按条码归集 uniqueValues（`SaleAssembler.mergeItems` 同步合并），校验 数量=qty/同单去重/码存在/条码匹配，**原子 `UPDATE ... SET status='1' WHERE id=? AND status='0'`**（affected=0 即并发/已上报/已领奖→抛错整单回滚）+落关联行；`rollback` 随 `SaleReturnService.submitReturn` 同事务：按退货行在明细关联码中 FIFO 挑 status='1' 的前 qty 个翻回「未上报」并清 report_order_no/time，**已领奖码跳过**（状态机 2 无回滚边）。
- **幂等**：submit 先查 requestId 命中即返回原单（不触码），重放自然只翻一次。
- **后台留痕查询**：`GET /fawrs/qrcode/scan-log/page`（uniqueValue/scene/result 过滤，类级 perms fawrs:qrcode:list）。
- **uni-app**：`scanContent()` API（POST /store-api/sale/scan）；扫码页分流——活码 URL 粗判（含 `?c=` 或 `c=..&s=`）必走服务端验签，普通条码同码本地合并免请求；一物一码逐个入清单（重复码/普通与活码混扫互斥 toast）；活码商品禁步进器（数量=码数，「活码×N」徽标）；提交 items 带 `uniqueValues`。
- **测试**：`QrcodeReportIntegrationTest` 5 例（种子 fawrs-qrreport-seed/clean.sql=双企业+组织+商品，码用 TenantHelper.dynamic+mapper 直造）；**全量回归 163 绿**（business 50+demo-erp 5+admin 108）；OEM 种子重生成（V16 入序列）。
- **坑**：模块级跑测试必须 `-DskipTests=false`（dev profile 默认 skip）+ `-am`（消本地仓缓存解析失败）；测试类辅助方法勿与 `MockMvcRequestBuilders.post` 静态导入撞名。

## 22. 领奖落地 H5（M11-11.5，2026-10-08）

- **V17**（dev/test 已执行）：`qrcode_wework_bind` 企微绑定表 + `qrcode_claim_log.amount_fen/channel` 放宽可空（V14 误 NOT NULL；MP insert NOT_NULL 策略跳 null 字段 → 失败留痕触发 doesn't have a default value，11.5 测试暴露）。
- **免登录端点**（security.excludes 4 路径，`QrcodeLandingController` 纯 HTML 字符串渲染仿 MpOauthController）：
  - `GET /fawrs/qrcode/r` 落地页：`TenantHelper.ignore` 全局查码（unique_value 全表 uk）→ **码属企业密钥验签**（码不存在与签名非法统一「无法验证的二维码，谨防假冒」，不泄露码存在性）→ scene=claim 留痕（anonymous，IP/UA）→ 状态文案（未上报/已领奖于X/活动窗外）→ **溯源展示**（trace_config 开关 brand/merchant/store/reportTime；商家/门店经 report_order_no 关联 sale_order）→ **本码首次查询/已被查询 N 次** → 已上报窗内给「添加企业微信领奖励（演示）」按钮。
  - `GET /wework/mock-add` Mock 加企微：生成 `wmock`+8 随机 uid 落绑定 → 欢迎语领奖链接 `/claim?c&s&uid`。
  - `GET /claim` 领奖页（uid 模拟企微 OAuth）：预检（绑定前置+四重）通过给「立即领取」POST 表单。
  - `POST /claim/do` 领取（@Transactional）：绑定前置 → 四重校验（已上报∧无成功领取∧活动启用且窗内∧uid 成功数<per_user_limit）→ 金额（fixed/random SecureRandom）→ **预算原子扣减**（`budget_used+a<=limit` 条件 UPDATE，0=已发完）→ **原子翻「已领奖」**（WHERE status='1'，败方预算补偿）→ claim_log（成功 success_uk=唯一值/channel=mock/MOCK 单号；失败 F+随机串+原因）。
- **脱敏**：`mask(uid)` 确定性（前2+***+后2），限领计数 eq 脱敏值可行；bind 表存原文（回调留痕）。
- **H5 渲染**：品牌主题色（tenant_brand，缺省 #2b6cb0/品牌官方）+ 状态徽标 + 溯源卡 + 动作按钮；escape 全量转义。
- **测试**：`QrcodeClaimIntegrationTest` 5 例（复用 fawrs-qrreport 种子；reportCode 走门店提交真实翻码）；**全量回归 168 绿**（business 50+demo-erp 5+admin 113）。
- **坑**：匿名上下文 `TenantHelper.getTenantId()` 空 → ignoreTable=true 不加租户过滤，全局查码仍需显式 `TenantHelper.ignore`（InterceptorIgnore 语义，跨调用一致性）。

## 23. 红包发放与防重（M11-11.6，2026-10-08）

- **V18**（dev/test 已执行）：`tenant_wework_config`（uk tenant_id；provider mock/wework；secret/APIv3 AES 存储；contact_config_id/qr_url「联系我」）+ 菜单 9014 企微凭证（fawrs:wework:config；仅同步管理员角色——**子账号不可管租户级凭证**，PRD §18.10）。
- **凭证服务**：`TenantWeworkConfigService`（仿 ErpConfigService：getByTenant=ignore 跨上下文、maskedView 密钥只回 has 布尔、save upsert 传空保持、ready 四要素判定、AES 复用 `fawrs.integration.qrcode.secret-key`）。
- **发放路由（V29 现状）**：`RedpackGateway` + `MockRedpackGateway` + 企业微信真实红包网关。只有显式 `provider=mock` 才模拟；`provider=wework` 配置不完整直接失败，不回退 Mock。发送结果未知时落 `UNKNOWN` 并按原商户单号查询，不换单重付。
- **落地页真实引导**：wework ready 且 contact_qr_url 非空 → 展示「联系我」二维码+「长按二维码领取现金奖励」（LandingModel.contactQrUrl），否则 Mock 按钮。
- **并发防重**：两线程同码同 uid 领取 → 原子翻码（WHERE status='1'）唯一胜者 + claim_log 成功 uk 双兜底；断言 成功仅 1 单/码只翻一次/预算只扣一份。
- **管理 API**：`GET/PUT /fawrs/wework-config`；前端 `views/fawrs/wework/config.vue`（路由 component `fawrs/wework/config`）。
- **测试**：`QrcodeRedpackIntegrationTest` 2 例；**全量回归 170 绿**（business 50+demo-erp 5+admin 115）。
- **顺修（既有阻塞）**：recharge/index.vue、billing/index.vue 三处悬空 v-else-if/v-else（历史重构残留）致 `pnpm build:dev` 失败——最小修复 v-if/去属性；与本任务无关但阻塞构建验证。

## 24. 真实凭证切换（M11-11.7，2026-10-08）

- **契约文档**：《WECHAT-COM-MAPPING.md》——当前实现以 V29 的临时联系我 `state`、欢迎语签名票据、`re_openid` 转换、`sendworkwxredpack/queryworkwxredpack` 和原商户单状态机为准；早期备选方案与待确认清单已由该文档 v2.0 替换。CREDENTIALS.md §6 区分租户级与平台级材料（企业出资/客户资产归企业）。
- **通道核查租户级**：`GET /fawrs/platform/integration/check?tenantId=X` 追加 `tenant-wework[X]` 项（mock→显式模拟 / 材料不全→501 缺项 / 齐全→可进入真实链路）；ServiceException(message, 501) 映射 501 状态。
- **历史演练说明**：早期版本曾允许假 wework 自动降级 Mock，该行为已删除；当前配置不全必须显式报错，不能显示模拟成功。
- **测试**：IntegrationCheckIntegrationTest.tenantWeworkCheck（try/finally 清配置）；**全量回归 173 绿**（business 50+demo-erp 5+admin 118）。
- **M11 验收达成**：导入生成码→QR 下载→店员扫码报销售→码翻已上报→顾客 H5 溯源→加企微（Mock）→收链接→领取成功翻已领奖；防重（原子翻码+成功 uk+限领）/防伪（HMAC sign+统一文案）/回滚（退货作废即滚）全过；子账号范围隔离正确（11.1）；组织重构后全量回归绿。

## 25. 企微真实链路（M11-11.8，2026-10-08）

- **V19 迁移与 V29 修正**：V19 增加 `agent_id/callback_token/callback_aes_key_enc`；V29 再增加支付应用、APIv2 密钥和加密 PKCS12 证书。消息就绪与红包就绪分别判断，真实红包不再使用 APIv3 密钥作为签名材料。
- **回调端点**：`GET/POST /fawrs/qrcode/wework/callback?tenantId=X`；GET 做 URL 验证，POST 解密并处理 `add_external_contact`，异常也答 success 防重推。旧 `/wework/oauth` 仅保留兼容提示，不再自动绑定。回调 URL 按 `tenantId` 路由，**每企业在自己企微后台登记自己的回调 URL**。
- **WeworkApiClient**：accessToken Redis 缓存（`global:fawrs:wework:access_token:{tenantId}` TTL 7000s，42001/40014 强制重取重试一次）；apiBase 配置 `fawrs.integration.qrcode.wework-api-base`（默认官方，application-test.yml 指向 127.0.0.1:18099 桩）。
- **当前绑定方案**：每个码创建临时「联系我」意图，随机 `state` 只存 SHA-256；加微回调校验 state 后绑定 `external_userid ↔ intent/code`，再用一次性 `welcome_code` 推送短期签名票据。直接访问 `claim?c&s&uid` 或伪造 OAuth 回跳不能获得真实领取资格。
- **红包通道**：V29 已实现 `sendworkwxredpack` 发送与 `queryworkwxredpack` 查询；历史“契约先行/自动降级 Mock”说明不再适用。
- **部署需用户提供**：HTTPS 域名+测试服务器；企微后台登记回调（Token/EncodingAESKey 自填后配入「企微凭证」页）；可信域名=claim-base-url 域；商户号材料（红包切真）。
- **测试**：WeworkCryptoTest 3 例 + WeworkLinkIntegrationTest 4 例（桩 18099）；**全量回归 178 绿**（business 53+demo-erp 5+admin 120）；admin 前端 `pnpm build:dev` 通过。

### 25.1 8081 历史冒烟实录（2026-10-08；旧 OAuth 方案，V29 起以 §32 为准）

- 凭证校验：42 位回调 AESKey 保存被拒（「必须为 43 位」防呆）；43 位保存成功，脱敏视图 msgReady/ready 双 true。
- 回调 URL 验证：openssl 手工构造加密 echostr → GET `/fawrs/qrcode/wework/callback?tenantId=100001` 原样返回明文；错签名 → 500「回调签名校验失败」。
- 历史 OAuth 拼装曾验证 authorize URL；当前已取消 OAuth 自动绑定，不能再把该记录当作现行领奖流程验收。微信 UA 落地页仍展示「联系我」二维码。
- Mock 回归：切回 mock 通道 → 上报 0004 → mock-add 绑定 wmock uid → claim/do 领取成功（1.00 元）→ 码翻已领奖 → 重复领取出「该奖励已于…领取，谨防假冒」→ claim_log mock/成功/100 分。

## 26. 小程序代发真实链路（M12，2026-10-08）

- **配置位**（`fawrs.integration.mp.wechat`）：`templateId`（模板库模板 ID，人工上传草稿→添加模板库后取得）、`templateDesc`（版本描述 {version} 占位）、`releaseApiBase`（ext.json 注入服务端地址=生产 API 公网域）、`autoRelease`（审核通过自动发布，默认 false）。
- **切真判定**：`codemgmtReady()`=provider=wechat 且 templateId 已配；未就绪四动作全部保留 Mock 状态机（draftId/auditId 带 MOCK- 前缀可辨）。
- **真实链路**：提交草稿=wxa/commit（模板+ext.json）→ 提交审核=wxa/submit_audit（item_list 自动组装 get_page 首页+get_category 类目容错）→ 审核结果事件（weapp_audit_success/fail 推送 /fawrs/wechatopen/notify → handleAuditEvent 按 appid 定位）→ 发布=wxa/release（autoRelease=true 则事件驱动自动发布）；撤销审核=wxa/undocodeaudit。
- **管理端**：代发页补撤销审核/体验码（base64 PNG 弹窗）/审核状态实时查/模板库核对弹窗；端点 `POST /release/undo-audit/{tenantId}`、`GET /release/qrcode/{tenantId}`、`GET /release/audit-status/{tenantId}`、`GET /templates`。
- **测试**：WechatOpenReleaseRealIntegrationTest 4 例（桩请求体断言 ext_json/item_list）；**全量回归 182 绿**；admin `pnpm build:dev` 通过。
- **上线待办**：templateId 配置（人工步）+ 第三方平台全网发布 + 租户小程序授权 + releaseApiBase 生产值 + modify_domain 代设合法域（API 已备，首次授权后调用）。

### 26.1 8081 冒烟实录（2026-10-08 22:40）

- `/fawrs/platform/wechatopen/templates`：Mock 降级正确回报 `codemgmtReady=false` + configuredTemplateId=null。
- Mock 代发回归：品牌保存→Mock 授权→提交草稿（draftId=MOCK-DRAFT-*、templateId=MOCK-TPL-0001）→提审（MOCK-AUDIT-*）→撤销审核（新端点，→draft 且 auditId 清空）全通。
- 体验码端点 Mock 模式明确拒绝（「代发真实通道未就绪（Mock 模式无体验码）」）。
- 通道核查 wechatopen 项正常回报 mock 全流程可用。

## 27. 演示模式（M13，2026-10-11）

- **后台配置**：系统管理→参数设置 三键——`fawrs.demo.mode`（off 默认/readonly 只读/reset 可写+每日重置）、`fawrs.demo.tenants`（演示租户号逗号列表，默认 100001,100002）、`fawrs.demo.reset-time`（默认 04:00）；改后 30s 内全平台生效（global 缓存 TTL 兜底）。
- **只读模式**：演示租户登录后一切写操作 403（admin/门店端双端），GET 与登录登出放行；非演示租户（含平台 admin）完全不受影响。
- **重置模式**：每日到点自动执行 `ruoyi-admin/src/main/resources/sql/fawrs-demo-seed.sql`（演示基线自包含：清演示租户业务+账号 → 重插 98 行基线：3 演示账号/2 商家/2 门店/4 店员/商品条码/活动+6 码全部未上报/余额 10 万件/企微 Mock）；`POST /fawrs/platform/demo/reset` 平台手动立即重置（演示前整理现场）。
- **横幅**：演示租户登录 admin 后页头常驻提示（只读=黄/重置=蓝，文案含重置时刻）。
- **演示基线维护**：基线变更时——dev 库整理好数据 → 重跑导出（脚本片段见 PLAN M13 段）→ 替换种子文件 → 随版本发布。
- **测试**：DemoModeIntegrationTest 2 例；**全量回归 184 绿**；admin `pnpm build:dev` 通过。
- **注意**：演示种子执行绕过 MyBatis 租户插件（JdbcTemplate 原生 SQL），清理/插入均按 tenant_id IN ('100001','100002') 过滤；新增演示租户时需同步重新导出种子。

### 27.1 8081 冒烟实录（2026-10-11 11:20）

readonly：csa GET 商家列表通 / POST 建商家 403「演示环境为只读模式」/ info 横幅只读文案 / admin（000000）active=false 不受影响。
reset：csa 建商家成功 → 平台 POST /fawrs/platform/demo/reset → 商家列表回基线 1 家（测试商家A1）/ info 横幅「数据每日 04:00 自动重置」。
已恢复 off（配置改库 + 清 global 缓存即时生效）。

### 27.2 平台演示账号（M13.1，2026-10-11）

- **账号**：`demo/123456`（平台 000000 登录，user_id=900021）；角色 `pdemo`「平台演示只读」（菜单=平台目录全部，不勾任何写按钮）；数据范围自定义=企业A（100001）+企业B（100002），越界访问其他企业 403。
- **只读机制**：`fawrs.demo.readonly-users`=demo（sys_config，逗号列表可加账号）→ 拦截器账号级分支，**独立于演示模式开关始终生效**（即使 mode=off，demo 号写操作仍 403「演示账号为只读」）；分工=角色管看得见什么（菜单+范围），配置+拦截器管能不能改（RuoYi perms 读写同字符，角色无法表达只读）。
- **admin 定位**：admin 保持超级管理员，不进演示名单、不受只读限制；`fawrs.demo.tenants` 只影响租户级演示模式，不影响 demo 账号级只读。
- **横幅**：demo 登录后页头提示「演示账号为只读…范围：演示企业A/B」（account 文案，与租户模式横幅区分）。
- **测试**：DemoModeIntegrationTest.platformDemoAccount（off 模式下 demo 登录→横幅→列表仅 A/B→越界 403→写 403→admin 同操作 200）；**全量回归 185 绿**。

**8081 冒烟实录（2026-10-11 12:22）**：demo/123456 登录 000000 → info 横幅 account 文案「演示只读账号…范围：演示企业A/B」→ 租户列表仅 100001/100002 → 越界 authorizer/100003 返回 403「无权查看该企业」→ POST /fawrs/platform/demo/reset 403「演示账号为只读」；admin 复验 info active=false、租户列表全量，不受只读限制。

## 27.3 租户到期管理（M14.1，2026-10-13）

- **配置**：参数设置两键——`fawrs.tenant.expiry-remind-days`（默认 7，0=关提醒）、`fawrs.tenant.expiry-auto-disable`（默认 1，每小时巡检到期自动停用）。
- **链路**：企业管理编辑 expire_time → 企业 admin 登录页头红色横幅（剩余天数+到期日）→ 到期巡检自动停用（status=1）→ 登录框架拦截（tenant.blocked/tenant.expired 双兜底）。
- **平台侧**：租户计费页「到期」列（红=已过期/橙=7天内/灰=长期）；运营报表「即将到期企业」表（30天内 top10）。
- **大坑**：改租户状态必须走 `sysTenantService.updateTenantStatus`（@CacheEvict 清 `sys_tenant#30d` 缓存）；直改库会留 30 天旧缓存，停用后仍可登录。
- **测试**：TenantExpiryIntegrationTest 3 例全绿。

## 27.4 运营看板与备份（M14.2/M14.4，2026-10-13）

- **看板**：平台运营→运营报表 12 卡片（新增近7日活跃企业/累计·今日扫码/红包笔数·金额）+即将到期表；口径=平台范围内实时聚合（子账号按范围过滤）。
- **备份**：`deploy/backup.sh`（环境变量注入，30 天滚动）；crontab 见 DEPLOY §5.1；MySQL 8 客户端连 5.7 加 `FAWRS_DUMP_EXTRA_OPTS=--column-statistics=0`。
- **隐私**：门店端「我的→隐私政策」静态页（H5/小程序同源）；微信后台登记指引见 docs/PRIVACY.md（审核前必配）。

## 28. 生产打包与环境变量（2026-10-11）

- **三件产物**（deploy/out/）：`ruoyi-admin.jar`（`mvn -P prod package`，active=prod）、`admin-dist/`（`pnpm build:prod`，API 前缀 /prod-api）、`app-h5/` + `mp-weixin/`（`pnpm build:h5` / `pnpm build:mp-weixin`，小程序产物供微信开发者工具导入上传草稿箱）。
- **环境变量清单**：`deploy/.env.example`（93 行分组注释：数据源/Redis/JWT 密钥/框架组件关闭/品牌/安全密钥/领奖落地页/存储/六域凭证/License；systemd EnvironmentFile 注入，宽松绑定覆盖 application.yml）。
- **prod yml 修复**：框架遗留 `spring.data.redis.password=ruoyi123` 删除（环境变量无法把密码「取消」，无密码 Redis 必踩）；验证留证：8082 实例 prod 包+环境变量启动成功，数据源/Redis 覆盖生效，`FAWRS_BRAND_PLATFORMNAME` 宽松绑定生效（brand 接口返回环境变量值）。
- **部署链**：`scp deploy/out/*` → 服务器 `/opt/fawrs/`（jar→server/、admin-dist→admin/dist/、app-h5→app-h5/、.env.example→/opt/fawrs/.env 填值）→ systemd 起服务 → nginx 挂域（docs/DEPLOY.md §2-§5）。

## 29. M15 账号命名与迁移（2026-11-15）

- 规则：新企业主管理员=`前缀@企业编号`（默认 admin、开户可改）；企业子账号=`前缀@企业编号`；新商家老板=`前缀@商家编号`，新商家编号至少 5 位。商家编号保留为业务字段，登录账号存入 `merchant.username`。
- 兼容：存量账号不批量改名；`merchant.username IS NULL` 的老商家继续按原编码登录，新账号走完整用户名。
- 本地迁移：dev/test 均执行 `V23__fawrs_role_menu_query_fix.sql`、`V24__fawrs_default_roles.sql`、`V25__fawrs_account_naming.sql`；含中文迁移的 mysql 命令必须带 `--default-character-set=utf8mb4`。
- 登录实现：未填企业编号时 `GlobalAccountService` 反查租户；`AuthController` 必须将 tenantId 写回 `PasswordLoginBody` 后再调用认证策略，不能只修改前面解析的 `LoginBody`。
- 定向验证：`mvn -P dev test -DskipTests=false -pl ruoyi-admin -am -Dtest='PlatformApiIntegrationTest#openTenant,SubUserIntegrationTest#merchantScope+autoGrantOnMerchantCreate+crudRoundTrip' -Dsurefire.failIfNoSpecifiedTests=false`。
- V24 迁移使用派生列 `m.mid`，角色 ID 从现有 924 号段最大值续号；全量回归 189 绿，OEM 空库生成及迁移重跑验证通过。
- 后续交互调整仅修改账号拼接与新增校验，不改变 V25 字段结构；老商家及既有短编号继续可用。

## 30. 商品 Excel 新增导入（2026-11-22）

- **V26 迁移**：已应用于本地 `fawrs/fawrs_test`；`product` 增加 `subcategory/series/wave`，`brand` 归一为非空，商品唯一键改为 `(tenant_id, brand, code)`。生产升级先执行 `server/script/sql/fawrs/V26__fawrs_product_excel_import.sql`，再替换后端和 Admin 产物。
- **固定模板**：品牌、货号、品名、颜色、尺码、条码、吊牌价、大类、小类、年份、季节、系列、波段、面料共 14 列；前六列必填。条码按独立文本值保存，不解析、不生成，也不以货号+颜色+尺码推断。
- **接口**：`GET /fawrs/product/import/template` 下载模板，`POST /fawrs/product/import` 上传 Excel；沿用 `fawrs:product:list` 页面权限。Admin 商品页提供“下载模板/新增导入”和行号错误结果弹窗。
- **仅新增**：已存在的企业+品牌+货号商品整批拒绝，不覆盖资料，也不追加 SKU/条码；已有商品通过后台编辑维护。商品下可有多 SKU，同 SKU 可有多条码，首条码为主条码。
- **事务与统计**：按 SKU 独立事务，单组失败不影响其他合法组；完全重复行计跳过，跨 SKU 重码及同商品资料不一致在写库前拒绝。返回 `total/success/failure/skipped/errors`，满足 `total = success + failure + skipped`。
- **定向测试**：`cd server && mvn -P dev -pl ruoyi-admin -am test -DskipTests=false -Dtest=ProductImportIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false`，17 项覆盖模板、必填/长度/价格、真实行号、多商品多 SKU 多条码、分组回滚、重复行、企业隔离和权限。
- **全量回归**：`cd server && mvn -P dev test -DskipTests=false` 共 206 项通过（business 53 + demo-erp 5 + admin 148）；Admin、H5、微信小程序生产构建通过。
- **OEM**：`deploy/gen-oem-seed.sh` 已重新生成包含 V26 的 `fawrs-oem-seed.sql`，生成物不可手改。

## 31. 溯源码 SKU 发码与单列标签打印（2026-12-06）

- **V27 迁移**：新增 `qrcode_trace_sequence`、`qrcode_batch_item`、`qrcode_print_template`；`qrcode_unique_code` 增加 `product_id/sku_id/batch_item_id`，`qrcode_batch` 增加 `generate_mode/total_quantity`。本地测试库已验证；存量 RDS 发布前先备份，并按 `docs/DEPLOY.md` §7 的 V27→V28→V29 顺序执行。
- **全局发号**：溯源码格式为 `SY + 全局序号`，由数据库单行序列原子分配，跨企业/活动/批次唯一；厂家条码只用于识别 SKU。新码保存商品、SKU、批次明细和打印快照，历史无 SKU 码继续兼容查询与旧上报。
- **发码接口**：`GET /fawrs/qrcode/sku/options` 搜索当前企业 SKU；`POST /fawrs/qrcode/batch/generate` 接收 `activityId/batchName/items[{skuId,quantity,seqLen}]`。单 SKU 最多 100000、单次合计最多 200000；旧 Excel 导入仍可用，但条码必须匹配已导入 SKU。
- **扫码上报契约**：门店扫溯源码后由后端直接返回 `skuId/sku/qrcode.traceCode`；提交明细优先使用 `skuId + traceCodes`，`uniqueValues` 仅为兼容别名。新码逐枚校验 SKU，不再走 ERP/OCR 兜底；活动商家范围在上报时校验。
- **标签打印**：模板 CRUD 位于 `/fawrs/qrcode/print-template`，打印页为 `GET /fawrs/qrcode/batch/{batchId}/print.html`。只支持单列纸，默认 40×30mm，宽高 15~100mm；QR Base64 内嵌，支持模板/SKU/起止序号筛选，单次最多 2000 枚。
- **Admin**：活动行新增“发码”，顶部新增“打印模板”，批次行新增“打印标签”；发码弹窗支持 SKU 搜索、清单数量/序号位数和总量校验。打印 HTML 经鉴权 request 获取后写入新窗口，避免把 token 放进 URL。
- **阶段一验证**：`Qrcode*Test + ProductImportIntegrationTest + Sale*Test` 定向通过；Admin、H5、微信小程序生产构建成功，H5 资源前缀为 `/h5/`。最终全量测试、App 类型检查和 V29 验证记录见 §32，不以本阶段记录代替最终验收。
- **OEM**：阶段一曾从 V1–V27 生成种子；最终空库种子必须包含 V28/V29，以 §32 的重新生成结果为准，不得手工编辑生成物。

## 32. 记录对账、企微红包与全链路收尾（2026-12-06）

- **V28**：补充上报单号、创建时间、扫码场景/结果、领取时间/状态索引；新增导出权限 `901302=fawrs:qrcode:export`，并同步套餐、存量 `admin/ops` 角色和新企业默认 `ops` 角色。
- **V29**：新增 `qrcode_add_intent`、`qrcode_payment_order`；`qrcode_unique_code` 增加 `claim_inflight_no/claim_bind_id`，`qrcode_wework_bind` 增加意图、用户哈希和加密 openid，`tenant_wework_config` 增加支付应用、APIv2 密钥、加密 PKCS12 证书及密码。
- **记录与导出**：Admin 提供码、扫码、领取/发放记录页签和码详情时间线；分页、详情、导出复用商家/门店数据范围。支付单支持按原 `mch_billno` 主动同步和对账导出，不提供换单号重付。
- **资金状态**：`PROCESSING/UNKNOWN` 占用预算和码锁；定时任务按 1/2/5/10/30/60 分钟退避查询原单。只有明确 `FAILED` 释放，`SUCCESS` 才将码置为已领奖。
- **顾客页**：优先使用批次 SKU 商品快照，历史码回退 SKU/厂家条码；展示系统溯源码、厂家商品条码、SKU、吊牌价及可选商家/门店/上报时间。退货清空当前上报关系后，从最近销售码关联显示历史上报门店/时间；处理中/未知支付单只显示处理中提示。
- **演示重置修复**：`fawrs-demo-seed.sql` 曾漏掉 `1013/901301/901302`，重置后 csa/csb 无法新增角色、发码和导出。已为两个企业管理员补齐，并在 `DemoModeIntegrationTest.resetMode` 断言重置后 6 条授权存在。
- **后端全量验证**：`mvn -P dev -pl ruoyi-admin -am test -DskipTests=false` 最终 BUILD SUCCESS；business 54、demo-erp 5、admin 209，合计 **268 项，0 失败、0 错误、0 跳过**。首次全量曾暴露上述演示重置权限回归，修复后重跑通过。
- **前端验证**：Node `v22.22.2` 下 `admin/npm run build:prod`、`app/npm run type-check`、`app/npm run build:h5`、`app/npm run build:mp-weixin` 均退出码 0；H5 入口资源为 `/h5/assets/...`，微信产物包含 `dist/build/mp-weixin/app.json`。
- **后端产物**：`mvn -P prod -pl ruoyi-admin -am package -DskipTests` 成功，生成 `server/ruoyi-admin/target/ruoyi-admin.jar`（约 137 MB）；编译目标为 release 17。
- **OEM**：`deploy/gen-oem-seed.sh` 从框架 SQL 连续执行 V1–V29、`oem_clean.sql` 后重新导出 `fawrs-oem-seed.sql`。已确认包含 `qrcode_batch_item/qrcode_print_template/qrcode_add_intent/qrcode_payment_order`、`claim_inflight_no/pay_cert_enc` 和 `901301/901302`；未手工编辑生成物。
- **未替代的人工验收**：真实企微 callback/客户联系/欢迎语、可信域名与真实证书仍需在部署环境验证；真实红包及原单查询必须取得负责人明确许可后用最小金额执行，不在自动化测试中转账。
