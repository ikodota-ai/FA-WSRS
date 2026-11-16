# 博翔零售快速报销售系统（FA-WSRS）· 实现计划

| 项 | 内容 |
|---|---|
| 版本 | v1.1（对应 PRD v2.1；2026-10-02 增补二期 M6-M10） |
| 日期 | 2026-10-01 |
| 依据 | `docs/PRD.md`（含 §17 OEM 贴牌私有化、§16 风险表二期候选） |

> 工程原则：**TDD + 真实运行验证**（每个任务带自动化测试并实际跑绿）；每里程碑交付「代码 + 测试报告 + 文档」；第三方集成全部 `enabled` 开关 + Mock 降级，无真实凭证不阻塞。

---

## 1. 仓库布局（monorepo）

```
FA-WSRS/
├─ docs/                 # PRD、本计划、接口文档、数据字典、部署手册（随代码版本维护）
├─ server/               # 后端：Spring Boot 3 多模块 Maven（基于 RuoYi-Vue-Plus 骨架裁剪）
│  ├─ fawrs-admin/       # 启动模块（Web/安全配置）
│  ├─ fawrs-framework/   # 框架层（若依骨架：RBAC/租户/字典/日志/任务）
│  ├─ fawrs-system/      # 系统管理（用户/角色/菜单/配置）
│  └─ fawrs-modules/     # 业务模块（自建）
│     ├─ masterdata/     # 商品/SKU/条码/图片
│     ├─ sales/          # 销售单/退货单/幂等/门店端 API
│     ├─ billing/        # 账户/扣费/档位/充值/微信支付/对账
│     ├─ erp/            # ERP 适配器/签名/异步推送/重试
│     ├─ notify/         # 公众号/短信/提醒
│     ├─ report/         # 报表/大屏聚合/导出
│     ├─ factory/        # 厂家域（看板/代付）
│     ├─ platform/       # 平台域（开户/配置中心/运营报表）
│     └─ wechatopen/     # 第三方平台授权/代发布/品牌下发
├─ admin/                # Web 管理端 SPA（Vue3+TS+Element Plus；批发商/厂家/平台三角色菜单域）
├─ app/                  # 门店端 uni-app（Vue3+TS+Vite；小程序/H5/App）
├─ screen/               # 智慧大屏（Vue3+ECharts；批发商版/厂家版；可并入 admin 独立路由）
├─ h5pay/                # 租户续费 H5（移动端；可并入 admin 独立入口）
├─ demo-erp/             # Demo ERP 模拟服务端（联调 + 自动化测试底座）
└─ deploy/               # Nginx 配置、systemd 单元、Flyway SQL 迁移、环境样例、部署脚本（不用 Docker）
```

## 2. 环境准备

- JDK 17、Maven 3.9+、Node 20+、pnpm、HBuilderX（门店端出包，后期）。
- 本地开发：本地安装 MySQL 5.7 + Redis（或直连阿里云 RDS 开发实例 / 云 Redis）；**不用 Docker**。
- 生产：阿里云 RDS MySQL 5.7 + 服务器本地 Redis + 阿里云 OSS（文件存储）+ Nginx + systemd（宝塔友好）。
- 文件存储：统一存储接口；生产接阿里云 OSS，本地开发无凭证用本地磁盘 Mock（接口一致）。
- 配置：`.env.example` 全量配置位留空；`*.enabled=false` + Mock 实现默认开启。

## 3. 里程碑任务拆解

### M1 底座 + 主链路（骨架/商品/扫码报销售）

> 进度（2026-10-01 晚）：M1 全部完成。1.1-1.5/1.9 后端完成（单测+集成全绿）；1.8 Mock 总开关完成（6 域接口+Mock/Demo 实现，切换集成测试全绿）；1.7 批发商后台完成（业务菜单 V2/V3 SQL + 工作台/商家/门店/商品/销售 5 页面，Playwright 浏览器实测通过）；1.6 门店端完成（uni-app Vue3+TS 自建骨架 `app/`：登录/首页/扫码报销售/查单/详情/我的 6 页面 + 品牌下发 + 条码解析接口，H5 构建通过、浏览器全流程实测：S001 登录→录码合并→提交→详情→查单→我的，admin 端跨端可见新单）。RuoYi-Plus-Uniapp 官方为付费闭源，改为 uni-preset-vue#vite-ts 自建。

| # | 任务 | 测试 |
|---|---|---|
| 1.1 | 引入 RuoYi-Vue-Plus 骨架并裁剪：保留 RBAC/租户/字典/日志/任务/代码生成；接 MySQL 5.7 + Redis；Flyway 接管业务迁移 | 骨架冒烟测试 |
| 1.2 | 六级组织模型落地：factory/tenant/**merchant**/store/salesperson + 平台/厂家/批发商三角色域；门店挂商家下；**商家/门店/店员三级账号登录**（bcrypt + 5 次锁 15 分钟；商家只读视图） | 登录/锁定单测 + 接口测试 |
| 1.3 | 门店端独立 Token 体系（aud=merchant/store/staff）与后台 Token（aud=admin/factory/platform）分离 | 越权访问 401/403 测试 |
| 1.4 | 商品主数据：product/product_sku/sku_barcode（一 SKU N 码，Code128/EAN-13）/product_image；CRUD + Excel 导入 | 条码唯一冲突、导入错误行测试 |
| 1.5 | 扫码报销售：条码命中 SKU、同码合并、request_id 幂等、明细快照、金额=吊牌价×数量（整数分运算，2 位四舍五入） | 命中/合并/幂等/金额精度单测 |
| 1.6 | 门店端 uni-app 工程：登录/首页（两大按钮）/扫码报销售页（H5 手动输码兜底）；服务端品牌配置下发 | 构建冒烟 |
| 1.7 | 批发商后台（admin SPA 租户域）：工作台、门店管理（建店自动生成默认营业员/重置密码）、销售查询 | 页面接口联调测试 |
| 1.8 | 第三方集成配置位 + Mock 总开关（pay/ocr/sms/mp/erp/storage） | Mock 切换测试 |
| 1.9 | 多租户隔离基线测试：跨租户读/写全拒 | 自动化（验收硬门槛） |

**M1 验收**：门店端（H5）登录 → 扫/输条码报一单 → 批发商后台可见；隔离测试全绿；`java -jar` 直接运行 + Nginx 反代即可访问。

### M2 OCR + 退货 + 大屏

> 进度（2026-10-02 凌晨）：M2 全部完成。2.1 吊牌解析器多样本单测 + 百度 OCR 客户端（凭证留空 Mock）；2.2 OCR 识别→草稿→确认→自动建档+报销售一体（门店端 `POST /store-api/ocr/recognize` + submit 草稿字段）；2.3 退货/作废（V4 SQL 退货单表+已退件数回落、状态机、幂等、可退数量并发守卫）；2.4 营业员管理（门店端增/停用/启用/设默认/重置密码，报单默认带出+多选，店员本人锁定）；2.5 门店端 OCR 页/详情退货/营业员管理页/扫码页营业员多选（H5 构建+浏览器全流程实测）；2.6 批发商大屏（`GET /fawrs/screen/stats` 5s Redis 缓存聚合 + admin 全屏暗色页：KPI/中国地图省份分布/门店商品TOP5/实时流水新单闪点，V5 菜单）；2.7 销售报表（`GET /fawrs/report/trend|rank|share` MySQL 5.7 兼容 GROUP BY+应用层聚合、FastExcel 销售单导出、报表页趋势图+占比饼图+排行表，V6 菜单）。集成测试 ScreenReportIntegrationTest 3 绿；全量回归 48 测试全绿。

| # | 任务 | 测试 |
|---|---|---|
| 2.1 | OCR 服务抽象 + 百度 OCR 客户端（enabled/mock）；吊牌解析（条码/货号/品名/颜色/尺码/吊牌价） | 解析器多样本单测 |
| 2.2 | OCR 报销售：识别 → 草稿（不落库）→ 确认 → 自动建档 + 报销售（与扫码共用下单领域服务） | 建档+报销售一体接口测试 |
| 2.3 | 退货/作废：部分退（可退数量校验）/整单作废、状态机流转、计费退回预留位 | 状态机/可退数量单测 |
| 2.4 | 营业员管理（增/停用/启用/设默认；停用软删）；报单默认带出 + 多选 | 软删与归属测试 |
| 2.5 | 门店端：OCR 页、历史单据、订单详情退货、营业员管理页 | 端到端脚本 |
| 2.6 | 批发商大屏：KPI/地图点阵/省份闪点/排行/流水/时钟；5s 轮询聚合接口（Redis 缓存热点） | 聚合接口压测（P95<1s） |
| 2.7 | 后台报表：趋势/排行/占比（MySQL 5.7 兼容：GROUP BY + 应用层聚合）+ Excel 导出 | 5.7 兼容 SQL 审查 + 导出一致性 |

**M2 验收**：OCR 边建档边报销售；退货后数据回落、可退数量正确；大屏 5 秒内闪点。

### M3 计费 + 支付 + 总后台

> 进度（2026-10-02 凌晨）：M3 全部完成。3.1 计费账户（V7 SQL 6 表；懒开户先查后插防死锁+乐观锁+流水 balance_after 快照单事务；`sale:{orderId}`/`return:{returnId}`/`recharge:{orderNo}` 幂等键；对账 reconcile 流水合计=余额；10 线程并发一致）；3.2 计费参数（platform_config 平台默认+tenant_billing_config 租户覆盖+阈值范围内自调+欠费额度/拦截开关 assertSubmittable 前置校验）；3.3 档位 CRUD/上下架（3 档种子）；3.4 微信支付 APIv3 Native（WechatPayService 下单签名/回调验签/AES-GCM 解密，凭证留空 501 降级 MockPayService：mock:// codeUrl + `/fawrs/pay/mock-notify`），到账双幂等（pay_order 状态机+uk transaction_id）；低余额 afterCommit+@Async MockSms 提醒；3.5 平台总后台（PlatformGuard 仅 000000：开户复用 SysTenantService 自动建账户+计费参数、停用/恢复、手动充值 operator 审计、跨租户流水/支付订单/运营报表）；3.6 配置中心（计费默认值+阈值可调范围+六域集成状态看板）；3.7 批发商计费充值页（余额卡/单价/阈值调整对话框、三档套餐卡、扫码支付对话框 3s 轮询+模拟支付、流水、充值记录）；3.8 续费 H5（`/fawrs/recharge` 静态路由无 Layout，移动端卡片式+底部弹层支付）。菜单 V7：9009 计费充值（批发商）+9100-9106 平台运营目录。跨上下文服务统一 TenantHelper.ignore（平台操作他租户时拦截器按登录租户追加条件的坑）。集成测试 Billing 5+Recharge 2+Platform 5 绿；全量回归 60 测试全绿；curl 17 项冒烟+Playwright 实测（平台 6 页/手动充值/批发商在线充值 2700/H5 充值 3800 全流程）。

| # | 任务 | 测试 |
|---|---|---|
| 3.1 | 计费账户：tenant_account + billing_flow（流水+余额快照单事务）；销售扣费/退货退回（幂等键唯一） | 并发扣费一致性、对账（流水合计=余额变动） |
| 3.2 | 计费参数体系：平台默认值（platform_config）+ 租户覆盖（平台代管）+ 阈值租户自调（范围内）；欠费额度与拦截开关 | 默认/覆盖/越界单测 |
| 3.3 | 充值档位 CRUD + 上下架 | 接口测试 |
| 3.4 | 微信支付 APIv3 Native：下单签名/回调验签/AES-GCM 解密/幂等到账（微信单号）；开发期 Mock 回调 | 签名/验签/重复回调幂等单测 |
| 3.5 | 总后台（platform 域）：开户（自动建计费账户+管理员）、停用/恢复、计费参数、手动充值（审计）、流水查询、支付订单、运营报表 | 开户联动/手动充值审计测试 |
| 3.6 | 平台配置中心：支付/公众号/短信/OCR/存储/第三方平台 凭证状态 + enabled 开关 + Mock 状态 | 配置生效测试 |
| 3.7 | 批发商后台：余额卡/流水/充值记录/在线充值扫码页（有厂家时只读「由厂家代付」） | 两种付款路径展示测试 |
| 3.8 | 续费 H5：余额/档位/支付/记录 | 移动端冒烟 |

**M3 验收**：报单扣件、退货退回、Mock 支付到账幂等；余额≤阈值触发提醒（Mock 通道写日志）；欠费开关拦截生效。

### M4 ERP 网关 + 厂家端

> 进度（2026-10-02 中午）：M4 全部完成。4.1 通用 HTTP form+HMAC-SHA256 适配器（HttpJsonErpClient：签名头/items JSON 序列化/40401→未建档）+租户级 ERP 配置（tenant_erp_config，app_secret hutool AES 加密存储、接口脱敏回显）+固定签名向量互验单测；4.2 demo-erp 独立 Maven 模块（端口 8090：三接口+SignVerifyFilter HMAC 校验+时间戳容差 300s+内置商品库 ERP000000001-3+故障注入/状态核查管理口+同单号幂等，可执行包 demo-erp-exec.jar）；4.3 erp_sync_log 留痕（请求报文/retry 计数/失败原因）+ErpCompensationJob 60s 扫 7 天内 retry<5 自动重推+手动重推，故障不阻塞报销售；4.4 OCR 未知条码 ERP 优先建档（ErpGateway 门面：租户配置启用→HTTP/demo；无配置→全局 demo 进程内兜底）；4.5 批发商 ERP 对接页（配置→测试→启用三步引导、测试查询实时联调、同步日志筛选/重推、标准接口文档下载 docs/ERP-API.md）；4.6 厂家域（平台开户复用 SysTenantService 自动建厂家套餐登录租户/关联批发商同步 tenant_billing_config.factory_id/解除显式清 null，厂家中心菜单 9200-9204+套餐 900003，FactoryGuard+FactoryScopeService 数据范围强制名下、越权 403）；4.7 厂家代付（代充值→扫码 Mock 支付→到账批发商账户，pay_order.payer_factory_id 留痕，代付中批发商自付被拒）；4.8 厂家大屏（静态路由 /fawrs/factory/screen：KPI/全国地图点击下钻省→市（adcode_full GeoJSON）/门店气泡含所属批发商/区域门店 chips/批发商排行/实时流水）。修复：FactoryStatsService 5 处 TenantHelper.ignore 误包 QueryWrapper 构造（应包 mapper 调用本身）+selectMaps DATE 列返回 java.sql.Date 强转 LocalDate 的 CCE；门店演示数据省市区乱码修复+dev_seed 补地理字段。集成测试 ErpHttp 5+Factory 2（含看板 KPI 数值断言）+demo-erp 5 绿；全量回归 73 测试全绿；curl 8 段冒烟+Playwright 实测（平台厂家管理开户关联/批发商 ERP 页实时查询命中/厂家看板真实 KPI/代付 ¥50 全流程到账/大屏下钻浙江省门店气泡）。

| # | 任务 | 测试 |
|---|---|---|
| 4.1 | ERP 适配器框架：Erpservice 领域接口（queryProduct/pushSaleOrder/pushReturn）+ 通用 HTTP JSON + HMAC-SHA256 适配器 | 签名算法单测（与文档样例互验） |
| 4.2 | demo-erp 模拟服务端：三接口 + 签名校验 + 内置商品库 + 故障注入开关 | demo-erp 自测 |
| 4.3 | 异步推送：单据事件 → 队列/定时补偿 → 推送 → erp_sync_log 留痕 + 手动重推；失败不阻塞报销售 | 故障注入下业务不阻塞 + 重推成功测试 |
| 4.4 | OCR 未知条码优先 ERP 查询建档策略 | 优先/回退分支测试 |
| 4.5 | 批发商后台 ERP 页：配置/测试商品查询/同步日志/重推/文档下载 | 联调（对 demo-erp） |
| 4.6 | 厂家域：factory 开户/关联租户；全国看板（分省/分批发商/趋势）；数据范围强制名下 | 厂家越权测试 |
| 4.7 | 厂家代付：厂家端代充值（微信扫码）→ 到账批发商账户 | 代付到账 + 批发商侧可见测试 |
| 4.8 | 厂家大屏：全国地图下钻到区县 + 所属批发商展示 | 聚合正确性测试 |

**M4 验收**：报单/退货自动推 demo-erp 成功回写；ERP 挂掉不影响报单且可重推；厂家代付到账。

### M5 通知 + 多品牌代发 + App 预留

> 进度（2026-10-02 下午）：M5 全部完成。5.1 notify 模块（V9：notify_log 场景/通道/触达/模板/参数/状态/失败原因/重发次数 + tenant_notify 接收人 uk tenant_id；三场景 low_balance/recharge_success/arrears 双通道 wechat_mp/aliyun_sms 按接收人配置投递，tenant_notify 优先、短信回退开户联系人手机号、无接收人记失败留痕、重发重新解析当前触达对象；BillingNotifyService registerAfterCommit 兼容无事务；真实通道适配器 WechatMpPlatformService/AliyunSmsService 凭证留空 501、dev 走 mock；平台-通知管理菜单 9108 + 批发商-通知记录 9011）；5.2 wechatopen（V10：wechat_open_authorizer token AES 加密库内密文、preauth 30min Redis 预授权码、mock:// 链接+模拟扫码回调、receiveComponentMessage ticket/unauthorized 事件、componentToken Redis 托管、接口脱敏回显，回调地址已加 security.excludes）；5.3 代发布（tenant_brand 品牌名/logo/主题色，renderExtJson 纯函数渲染 ext.json，commitDraft/submitAudit/publish/reject 状态机、版本 1.0.0 递增，平台-小程序代发页三段式：品牌配置→授权托管→发布流水线 steps+历史）；5.4 门店端品牌下发（/store-api/auth/brand?tenantId= 租户品牌优先回退平台，app/src/ext.ts 代发注入位+H5 ?tenant= query 覆盖，store/brand.ts 缓存+CSS 变量 --brand-color，登录/首页/我的三页品牌化）；5.5 App 打包预留（manifest app-plus screenOrientation+iOS 隐私描述 + docs/APP-PACKAGE.md）；5.6 运维加固（deploy/ 四件套 backup.sh 14 天保留/fawrs-server.service/nginx.conf 单域名分路径/.env.example + log-alert.sh，docs/DEPLOY.md 可复现上线手册/DATA-DICTIONARY.md 27 业务表/API.md 26 控制器 110 接口/PERF-REPORT.md 基线，perf-test.py 轻压测含断言）。修复：perf-test 同账号并发登录挤出 token 致 401（登录压测先行+后续重签+ok() 断言 code=200）。集成测试 Notify 1（接收人→欠费双通道→充值→余额不足→无接收人失败→重发重解析→越权 403）+WechatOpen 1（两租户品牌互斥/Mock 授权全流程/AES 留证/状态机/取消授权后 commit 报错）绿；全量回归 75 测试全绿；Playwright 实测（平台通知管理记录+接收人配置 tab、租户 100001 UI 全流程品牌→授权→ext.json→草稿→审核→发布 released、批发商通知记录租户隔离）；curl 实测租户 100002 API 全流程代发 released，品牌互斥（潮流鞋仓 #409EFF / 批发商B云店 #67C23A）。

| # | 任务 | 测试 |
|---|---|---|
| 5.1 | notify 模块：公众号模板消息 + 阿里云短信（enabled/mock）；余额不足/充值成功/欠费三场景 + notify_log + 重发 | 触发/失败留痕测试 |
| 5.2 | wechatopen 模块：第三方平台授权事件接收、component_token 托管、预授权码、authorizer 保存（加密）；开发期 Mock 授权流 | Mock 授权全流程测试 |
| 5.3 | 代发布：品牌配置 → ext.json 渲染、模板库/草稿/提交审核/发布、状态跟踪（真凭证后接真实 API） | ext.json 渲染单测 |
| 5.4 | 门店端品牌下发联调（ext.json 租户标识 → 品牌配置 → 运行时品牌化） | 两租户品牌化互斥测试 |
| 5.5 | App 打包预留：manifest app-plus 配置 + 出包文档 | 文档审查 |
| 5.6 | 运维加固：备份脚本、日志/告警、性能压测报告、部署手册/数据字典/接口文档终版 | 部署演练 |

**M5 验收**：提醒触达（Mock 通道全链路）；一套模板向两个 Mock 授权租户「代发」全流程跑通；部署手册可复现上线。

---

## 3.1 二期里程碑（M5 之后，2026-10-02 规划）

> 排序逻辑：M6 OEM 打包（PRD §17 已设计、纯工程收敛，直接支撑代理商营收场景）→ M7 凭证真实化（自营上线与 OEM 交付的共同前置；其中微信第三方平台真实化是唯一隐藏开发量项）→ M8 真实 ERP 厂商（依赖厂商账号到位，管家婆先行立模板，其后按账号到位滚动）→ M9/M10 增值项（主链路稳定后按需拉动；M9 复用 M5 通知通道，M10 含项目定制属性）。

### M6 OEM 贴牌私有化 + 授权机制（依据 PRD §17）

> 进度（2026-10-02 傍晚）：M6 全部完成。6.1 品牌包（deploy/brand.example.env 5 键值双引号包裹 + brand-pack.sh 按品牌 env 一键构建：VITE_* 进程环境变量注入覆盖 .env 文件（Vite 优先级机制）、node<20 自动切 nvm v22、产物含 dist/server-brand.env/app-manifest.snippet/MANIFEST + brand-check.sh 品牌断言：标题版权含品牌名且无博翔/RuoYi 残留；源码收敛：admin .env VITE_APP_LOGO_TITLE、首页 hero 与大屏标题参数化 import.meta.env.VITE_APP_TITLE、Navbar 移除 ruo-yi-git/ruo-yi-doc 组件、notice 删「前往gitee」页脚、AuthController SSE 欢迎语改 SpringUtils.getApplicationName()；云销通品牌包 brand-check 6 项全 OK）；6.2 OEM 种子（deploy/gen-oem-seed.sh：临时库导 ry_vue_5.X + V1-V10 版本序 + oem_clean.sql 裁剪 → mysqldump 产出 script/sql/fawrs/fawrs-oem-seed.sql 防漂移；裁剪：平台租户/部门/管理员去个人化、演示部门 101-109、演示用户/角色 3,4、sys_post、菜单 4/5、V2 演示批发商 900001/900002 账号体系、V3 演示租户字典/配置副本、test_demo/test_tree、sys_notice；验证 49 表/1 租户/1 用户/144 菜单/16 平台配置/0 订单）；6.3 授权（org.dromara.fawrs.license 包：LicenseProperties fawrs.license.* 默认关、LicenseInfo payload issuer/machineCodes/expiresAt/tenantLimit(-1 不限)、MachineFingerprint sha256(macHex|hostname) 与 shell 严格同算法、LicenseService RSA-SHA256 验签+evaluate 纯函数+@Scheduled 复检、LicenseReadonlyInterceptor 非 GET 且非 /auth|/store-api/auth 前缀 → 403、LicenseRunner exit 策略、批发商计数 TenantHelper.ignore 按 package_id=900001；许可格式 base64url(payloadJson).base64url(签名) 无填充；deploy/license-gen.sh keygen/sign（openssl RSA2048）+ machine-fingerprint.sh）；6.4 手册（docs/OEM-INSTALL/UPGRADE/OPERATION/BRANDING 四册）。测试 11 绿（LicenseServiceTest 7：六评估用例+签发/验签/篡改/缺文件+指纹格式；LicenseIntegrationTest 4：有效读写放行/过期读放行写 403 登录白名单/超限拦截后恢复/缺文件拦截）；全量回归 86 测试全绿（fawrs-business 22 + demo-erp 5 + ruoyi-admin 59）。演练 /tmp/fawrs-oem-drill（独立库 fawrs_oem_drill + 实例 8084 + redis db=3）：openssl 签发→Java 验签 VALID 互通；SSE 欢迎语贴牌「云销通」；空库开户 876527→M100/S100/DR001→门店报单 SO202610021735441945（2件¥598）→计费扣减→欠费 Mock 短信提醒→demo-ERP 推送成功（一单验证三模块）；过期许可重启→EXPIRED 只读（登录白名单 ok/GET ok/建商家 403/报单 403）；换有效许可（2027-12-31/上限5）重启→恢复读写（报单 SO202610021747377969 成功）。修复/坑：①数据源覆盖键是 spring.datasource.dynamic.datasource.master.url（dynamic-datasource 挂在 spring.datasource 下，不是 spring.dynamic.*），写错键静默连错库——演练租户 604890 一度写进 dev 库，已 API 逻辑删+物理清 sys_tenant/user/role/dept/dict/config；②.env.example 重写：原 FAWRS_DB_URL 等键虚构（application-prod.yml 为若依原版硬编码从不消费），改为真实 Spring 宽松绑定键（SPRING_DATASOURCE_DYNAMIC_DATASOURCE_MASTER_*/SPRING_DATA_REDIS_*/FAWRS_INTEGRATION_*），fawrs-server.service 配 EnvironmentFile=-/opt/fawrs/.env，DEPLOY.md §3.2 同步。**M6 验收三项全部达成**：干净目录+空库装出贴牌实例跑通主链路 ✅；license 过期进入只读 ✅（且换有效许可重启恢复）；品牌包产物无「博翔」字样 ✅。

| # | 任务 | 测试 |
|---|---|---|
| 6.1 | 贴牌配置位收敛 + 品牌包构建脚本：核查 §17.2 五项配置位真实覆盖（标题/版权/logo/服务名/平台名客服），收敛散落项（登录页页脚、侧栏 logo、favicon、根路径欢迎语、门店端默认品牌 fawrs.brand）；`deploy/brand-pack.sh` 按品牌清单（env 文件）一键构建品牌 dist + 配置样例 | 构建产物品牌断言（grep dist 标题/版权/无残留默认字样） |
| 6.2 | OEM 初始化种子包：空库一键初始化 SQL（框架表 + 业务表 V1-V10 合并 + 基础套餐/角色/字典/平台配置种子，**不含任何演示数据**）+ 生成脚本（迁移合并 + 种子裁剪，防手工维护漂移） | 空库导入 → 启动 → admin 登录 → 开户批发商全链路冒烟（独立 schema 集成测试） |
| 6.3 | 授权许可机制（默认关，`fawrs.license.enabled`）：license.lic 签名许可文件（payload：机器指纹 hash + 到期时间 + 批发商数上限 + 签发方，**RSA-SHA256 验签**，私钥平台保管公钥随包）；启动校验（无文件/验签失败/指纹不符按策略拒绝启动或降级）；运行期定时复检，到期/超限进入**只读模式**（写接口统一拦截返回授权异常码，读不受影响）；平台侧签发工具 `deploy/license-gen.sh` | 签发/验签/篡改拒绝/过期只读/超限只读/指纹不符 六用例单测 + 集成 |
| 6.4 | OEM 交付手册：安装手册（DEPLOY.md 裁剪 OEM 视角）、升级手册、运营手册（开户/计费/代发/通知配置）、品牌更换手册 | 文档审查 + 干净目录按手册演练一次（本机第二 schema 模拟） |

**M6 验收**：干净目录 + 空库按手册装出一套贴牌实例并跑通主链路；license 过期实例进入只读；品牌包产物无「博翔」字样（除声明位）。

### M7 真实凭证切换 + 第三方平台真实化

> 进度（2026-10-02 晚）：M7 全部完成。7.3 微信第三方平台真实化（核心）：`WXBizMsgCrypt` 从零实现（AES-256-CBC 密钥=Base64(aesKey+"=") IV=密钥前16字节 + PKCS7 块32 + 明文 random16+len4网络序+msg+appId 尾校验 + SHA1 sort 签名），**过官方测试向量**（WxJava WxCryptUtilTest 同源：固定 randomStr 确定性加密字节级一致短/长 XML 双向量、解密还原、验签拒绝、AppId 校验、43 位密钥校验，8 单测）；`WechatOpenApiClient` 真实 API（component_token 换取+Redis 110min 托管+10min 定时复检、pre_auth_code、auth_code 换授权方 token、30min 巡检刷新满 90min 授权方 token；`apiBase` 可覆盖指本地桩联调）；notify 控制器双模（mock 明文 JSON / wechat 加密 XML 验签解密，XXE 防护，landing 回跳页 auth_code 绑定返回 HTML）；`WechatOpenService` 接真实分支；admin 代发页按 `/mode` 隐藏 mock 入口；新配置键 authRedirectUri/oauthRedirectUri/apiBase。7.4 openid 收集（`MpOauthService`+`MpOauthController`：snsapi_base 链接 state 10min 一次性（global: Redis 键豁免租户隔离）、callback/mock-callback 免登录 HTML 结果页、code 换 openid 回写 tenant_notify 保留手机号、批发商通知页「微信绑定 openid」入口+api）。7.2 通道核查（`IntegrationCheckService`+`/fawrs/platform/integration/check`：五通道 OK/501/SKIP/FAIL+原因+耗时，mock 轻量演练、disabled SKIP、真实 provider 凭证校验+最小真实调用（支付查 v3 证书/公众号取 token/短信可选实发/OCR 取 token/第三方平台取 component_token）；`deploy/channel-check.py` 登录+汇总+退出码）。7.1 `docs/CREDENTIALS.md` 五通道各一页（申请入口/资质/配置键/回调登记/常见坑，对照 .env.example 已补三新键）。7.5 演练+`docs/GO-LIVE-CHECKLIST.md` 留档（`deploy/mock-wechat-api.py` 本地微信桩 + `deploy/wx-ticket-push.py` **python 实现 WXBizMsgCrypt 加密推送 → Java 验签解密互通 success**；三步证据：留空 501 实录/mock 全绿实录/真链路（桩）全绿+授权绑定+openid 回写实录；含一次 stub appid 打真实微信返回 invalid appid 的出站留痕）。**重大坑：RuoYi 租户 Redis 键前缀**（TenantKeyPrefixHandler 按登录租户前缀 Redis 键）——匿名微信推送写的 ticket 在平台管理员（000000）请求里读成 `000000:` 前缀 → 静默 miss；修复：平台级键统一 `global:` 前缀豁免（ticket/component_token/preauth/mp access_token/oauth state），M5 未暴露因读写同在管理员上下文。另修：preauth 提取预授权码未截 & 后参数；WechatMpPlatformService 硬编码 api.weixin.qq.com 改走 apiBase。新增测试 12 绿（WXBizMsgCryptTest 8 + WechatOpenRealIntegrationTest/MpOauthMock/MpOauthReal/IntegrationCheck 各 1，后三含 JDK HttpServer 本地桩）；全量回归 **98 测试全绿**（fawrs-business 30 + demo-erp 5 + ruoyi-admin 63）；M5 mock 回归绿。**M7 验收全部达成**：五通道清单走通（CREDENTIALS.md + channel-check.py 实录）、加解密过官方向量、openid 最小链路打通、GO-LIVE-CHECKLIST 留档。

| # | 任务 | 测试 |
|---|---|---|
| 7.1 | 《联调清单（凭证类）》`docs/CREDENTIALS.md`：每通道一页——申请入口/主体资质/配置键清单/回调 URL 登记项/常见坑（微信支付/公众号/短信/百度 OCR/微信第三方平台） | 文档审查（对照 .env.example 配置键逐项核对） |
| 7.2 | 通道切换核查脚本 `deploy/channel-check.py`：逐通道健康检查（支付下单→查单、公众号模板消息到测试号、短信到测试手机、OCR 识别样张、第三方平台 component_token），逐项输出 OK/501/失败原因 | mock 模式下脚本全绿（纳入回归） |
| 7.3 | 微信第三方平台真实化：WXBizMsgCrypt 消息加解密（encodingAESKey）、component_access_token/authorizer_token 真实获取与刷新托管、真实预授权码、**全网发布**自动化测试用例适配与审核材料；provider=wechat 时隐藏 mock-authorize | 官方加解密测试向量单测 + M5 Mock 回归不破坏 |
| 7.4 | 公众号 openid 收集链路：模板消息触达依赖用户 openid——微信网页静默授权（snsapi_base）最小链路拿 openid 回写 tenant_notify（替代平台手填）+ 配置位 | mock 微信 oauth 回调集成测试 |
| 7.5 | 生产演练：按手册用测试凭证（微信支付沙箱/测试公众号/短信测试签名）完成一次端到端切换演练，`docs/GO-LIVE-CHECKLIST.md` 勾选留档 | 演练记录 + 每通道「留空 501 → mock 绿 → 真凭证绿」三步证据 |

**M7 验收**：五通道切换清单全部走通；第三方平台加解密过官方向量；openid 最小链路打通；GO-LIVE-CHECKLIST 留档。

### M8 真实 ERP 厂商接入（管家婆先行）

> 进度（2026-10-02 深夜）：M8 全部完成。8.1《ERP-GJP-MAPPING.md》：管家婆开放平台无公开 API 门户，按其已知接口风格（HTTP POST + appkey/appSecret + MD5 签名 + JSON 报文 + F 前缀字段习惯）自定义契约，三接口字段映射/错误码映射（GJP-404 对齐 40401 未建档语义）/分页限流约定成文，§6 待真实账号确认清单 5 项（报文基线/颜色尺码字段名/签名细节/错误码全集/门店仓库映射）届时只动适配器层。8.2 适配器：`GjpSignUtil`（标量参数 key 升序无分隔拼接 k1v1k2v2…、前后包 appSecret、MD5 大写 hex；FItems 等数组不参与签名）+ `GjpErpClient`（JSON body 提交标量一律 JSON 字符串、响应 {success,errorCode,errorDesc,result}、GJP-404→null 转 OCR 建档、超时 3s/5s 与 http 适配器一致）；demo-erp 扩展 gjp 报文形态第二 profile（`GjpApiController` /gjp/api/product/get|saleorder/create|returnorder/create F 前缀字段幂等留痕 + `GjpSignVerifyFilter` 请求体可重复读包装验签 MD5+300s 容差 + `GjpDemoSignUtil` JDK 实现供厂商参考；内置凭证 gjp-demo/gjp-secret-dev-only，管理口与 demo 形态共用），`--spring.profiles.active=gjp` 启动即为管家婆形态、默认形态零影响。8.3 切换面：`ErpGateway` gjp 分支 + `ErpConfigService` 放开 gjp 类型（baseUrl/appKey/appSecret 同 http 校验、AES 加密存储）；admin ERP 页厂商下拉（通用 HTTP JSON/管家婆/Demo + 用友/金蝶「规划中」disabled 预留）；ERP-API.md §7《管家婆接入备忘》（差异对照/路径字段/联调切换三步）。8.4 占位：MAPPING §7 用友 yonyou/金蝶 kingdee 预留 erp_type 与滚动排期模板。测试 12 绿：`GjpSignUtilTest` 6（三固定向量 python 交叉计算 + 顺序无关/格式/往返/错密钥/超时）+ `ErpGjpContractTest` 6（三接口直连契约含未建档 null/幂等/错密钥 GJP-401/故障 GJP-500 + 门面解析 gjp→GjpErpClient/缺参校验/停用 null + 业务全链路：销售回写 GJP-S-/故障注入不阻塞+手动重推 retry=2/退货回写 GJP-R-/未知条码 ERP 优先建档）；M4 回归绿（ErpHttpIntegrationTest 5 + ErpSignUtilTest 5，门面业务零改动证明）；全量回归 **110 测试全绿**（fawrs-business 36 + demo-erp 5 + ruoyi-admin 69）。沙箱留证（/tmp/m8-gjp-sandbox-evidence.log）：8081 新 jar + demo-erp gjp@8091，租户 100001 配 gjp → ①商品查询 found（ERP1001/259.00 映射正确）→ ②报销售 SO202610022321345308 异步推送 sync_log success 回写 GJP-S- 单号、demo-erp 按 F 报文留痕 → ③退货 RT20261002232139619 回写 GJP-R- 单号；留证后租户配置恢复 http@8090。**M8 验收全部达成**：管家婆适配器过契约测试并沙箱跑通三接口 ✅；新增厂商只动适配器层（ErpGateway 一个分支 + ErpConfigService 类型放开，门面与业务零改动，M4 集成测试回归证明）✅。

| # | 任务 | 测试 |
|---|---|---|
| 8.1 | 厂商调研与接口映射：首接厂商默认管家婆（辉煌/分销系列 HTTP 开放接口；最终以先拿到账号的厂商为准），输出《接口映射表》（商品查询/销售推送/退货推送 ↔ 三接口字段映射、认证方式、分页与限流） | 文档审查 |
| 8.2 | 管家婆适配器 + 模拟服务端：按 M4 ErpClient 接口实现 GjpErpClient（认证/报文/错误码映射/40401 未建档语义对齐）；demo-erp 扩展管家婆报文形态（第二 profile）作契约测试底座 | 报文序列化/签名单测 + 对模拟端契约测试 |
| 8.3 | 沙箱联调与切换：租户 ERP 配置新增厂商类型下拉（demo/通用 http/管家婆，预留用友金蝶）；《管家婆接入备忘》增补进 ERP-API.md | 沙箱三接口联调留证 + M4 集成测试回归 |
| 8.4 | 用友/金蝶/自定义：按「调研 → 适配器 → 模拟端 → 契约测试」同模板逐个接，拿到哪个厂商账号先做哪个（占位任务，滚动排期） | 同 8.2/8.3 |

> 进度（2026-10-03）：**8.4 落地——用友/金蝶适配器同模板接入完成**。为演练异构协议可插拔，两厂商各选一种与 GJP 不同的真实认证模式：**用友**（erp_type=`yonyou`，类 YonSuite：appId/appSecret 换 access_token 缓存复用 + 40103 自动重取重试，camelCase 字段 + details 明细 + code "00000" 成功包络，40404→null）；**金蝶**（erp_type=`kingdee`，类 K3Cloud：登录换 sessionId + kdservice-sessionid 头 + 40100 自动重登录重试，嵌套 Result/ResponseStatus 包络 + F 前缀字段 + FEntity 明细，40401→null）。交付：契约文档《ERP-YONYOU-MAPPING.md》《ERP-KINGDEE-MAPPING.md》（各含待真实账号确认清单 5 项）+ ERP-API.md §8/§9 备忘；适配器 `YonyouErpClient`/`KingdeeErpClient`；demo-erp 第三/四报文形态 profile（`YonyouApiController`+`YonyouAuthFilter` token 签发/校验、`KingdeeApiController`+`KingdeeSessionFilter` 会话签发/校验；管理口新增 revoke-auth 吊销演练自动重取 + 签发/登录计数）；ErpGateway 两个分支 + ErpConfigService 类型校验重构为 TYPES Map 驱动（新增厂商=一行+一分支）；admin 下拉启用用友/金蝶。测试 12 绿（ErpYonyouContractTest/ErpKingdeeContractTest 各 6：token/会话缓存只签发一次断言 + 吊销自动重取 + 直连契约 + 门面解析 + 业务全链路 YY-S-/YY-R-、KD-S-/KD-R- 回写 + 故障重推）；全量回归 122 绿（fawrs-business 36 + demo-erp 5 + ruoyi-admin 81）。沙箱留证（/tmp/m8-yy-kd-sandbox-evidence.log）：8081 + demo-erp 8092(yonyou)/8093(kingdee)，租户 100001 先后切换两厂商跑通三接口（ERP 侧 details/FEntity 报文留痕），恢复 http@8090 复测通过。修复：JSON 数字金额 Jackson 解析丢 scale（329.00→329.0），断言改 compareTo。至此五适配器谱系（demo/http/gjp/yonyou/kingdee）齐备，真实厂商账号到位后按各 MAPPING 文档待确认清单核对即可切真。

**M8 验收**：管家婆适配器过契约测试并沙箱跑通三接口；新增厂商只动适配器层（门面与业务零改动，以既有集成测试回归证明）。

### M9 门店消息中心（政策下发 + 缺货上报，增值项）

| # | 任务 | 测试 |
|---|---|---|
| 9.1 | 消息域建模：`notice`（发布方=批发商[平台可选]/标题/内容/附件图/目标范围=全部或指定门店/有效期）+ `notice_read`（门店已读回执）+ `store_stock_alert`（店员缺货上报：条码/款号/备注/照片可选/处理状态） | 模型迁移 + 租户隔离测试 |
| 9.2 | 批发商消息中心：发布/撤回/已读率查看（批发业务菜单）；缺货上报列表 + 处理流转（待处理/已补货/已忽略） | 接口测试（发布→已读率聚合正确） |
| 9.3 | 门店端消息：首页消息角标 + 列表/详情 + 已读回执；扫码后一键报缺货入口；新消息经 M5 notify 通道提醒（租户级开关，默认关） | 门店端接口集成测试（角标计数/已读幂等） |
| 9.4 | 平台政策下发（可选灰度）：平台 → 全部批发商门店的系统公告 | 接口测试（平台发布跨租户可见且租户不可见他租户口径正确） |

**M9 验收**：批发商发政策 → 门店端可见且已读回执正确；店员报缺货 → 批发商列表可见并处理流转；复用通知通道不破坏 M5 回归。

### M10 大屏升级 + OCR 大模型升级位

| # | 任务 | 测试 |
|---|---|---|
| 10.1 | 大屏 4K 自适应：基准 1920×1080 设计稿 transform scale 等比适配 3840×2160，字体/地图/表格密度自检 | 4K 分辨率截图比对无变形 |
| 10.2 | 多屏联动（定制位）：大屏 URL 参数 screen_id + 指令通道（先 5s 轮询 command 表，预留 WebSocket 升级位）；主控页下发「切屏/下钻某省」→ 其他屏跟随 | 双屏联动联调留证 |
| 10.3 | OCR 大模型结构化解析升级位：OcrService 新增 llm provider（LlmOcrService：endpoint/key 配置位 + prompt 模板可配 + JSON 结构化输出解析校验 + 失败回退百度）；吊牌样张评测集（≥20 张）准确率对比报告 | llm mock provider 集成测试 + 评测报告入库 |
| 10.4 | 大屏性能回归：PERF-REPORT.md 增补大屏接口新基线 | 压测脚本复跑 |

**M10 验收**：4K 屏无变形；双屏联动下钻一致；llm provider mock 过集成测试且评测报告留档。

### M11 一物一码（活码）营销体系 + 组织模型重构（租户中性化，依据 PRD §18）

> 顺序逻辑：11.0 组织重构是地基（术语/权限/厂家视角），11.1 子账号依赖之；11.2-11.7 活码主线按「建模 → 生成 → 上报 → 领奖 → 通道」推进；每步可独立验收。

| # | 任务 | 测试 |
|---|---|---|
> 进度（2026-10-07 晚）：**11.0 组织模型重构（租户中性化→企业）完成**。① V11 迁移（`V11__fawrs_enterprise_refactor.sql`）：RuoYi 租户管理全链改名企业管理（菜单 6/121/122/1606-1615 含 remark）、批发业务→企业业务（9000）、套餐 900001→企业标准套餐、角色→企业管理员；删除厂家域菜单（9107+9200-9204 含 role_menu）与厂家套餐 900003；`tenant_billing_config.factory_id`/`pay_order.payer_factory_id` 列下线；`factory`/`factory_tenant` 表 drop。② 厂家域代码删除：`fawrs.factory` 整包（6 文件）、`PlatformFactoryController/Service`、`FactoryIntegrationTest`、`RechargeFlowIntegrationTest.factoryPaidBlock`；计费域清理（TenantBillingConfig/PayOrder 字段、BillingParamService.EffectiveParams、BillingController factoryPaid 与代付拦截、RechargeService 代付分支、PlatformTenant 开户/参数/列表 factoryId）；`BIZ_RECHARGE_FACTORY` 常量和 flow/payOrder 页面「厂家代充/代付」label 保留为存量流水展示。③ 前端：删 `views/fawrs/factory/`（4 页）+ `platform/factory.vue` + `api/fawrs/factory.ts` + 路由 `/fawrs/factory/screen`；tenantBilling/wechatopen/notify/recharge/billing/index.vue 清理 factoryId/factoryPaid/批发字样；首页（产品介绍页）按 B 方案重写（平台/企业/商家/门店/店员五级）。④ 种子：dev_seed.sql 批发商A/B→企业A/B；dev 库飞跃鞋业演示厂家（814714 fadmin）物理清理（user/role/dept/dict/config/tenant 全 0）；**fawrs-oem-seed.sql 重新生成**（V11 已入序列）——发现并修复 gen-oem-seed.sh 依赖连续版本号（V11 缺口会 break 丢后续迁移）→ 重构迁移定版 V11。⑤ 坑：厂家域表在测试清理 SQL（fawrs-sale-clean.sql）同步删行；测试库/开发库均执行 V11。⑥ 回归排障（10-07 晚续）：`PlatformTenantService.tenantList` 厂家排除逻辑残留（查已 drop 的 factory 表→列表 500→开户断言失败）→ 删除该逻辑及孤儿 `org.domain.Factory`/`FactoryMapper`；4 个 ERP 契约测试 8080 冲突=10-05 旧 jar 残留进程占用（已杀）；`LicenseIntegrationTest.overLimitThenRecover` 写死 limit=10 被测试库累积租户（50+）顶爆→改动态计数（limit=当前数-1 触发 OVER_LIMIT、=当前数恢复 VALID）。**全量回归绿：119 测试 0 失败**（fawrs-business 36 + demo-erp 5 + ruoyi-admin 78）。DEV-ENV §16 同步。

> 进度（2026-10-07 深夜）：**11.1 子账号与数据范围完成**。① V12 迁移（`V12__fawrs_subuser_scope.sql`，dev/test 已执行）：`user_merchant_scope`/`user_store_scope` 两表（uk 用户+目标，租户拦截器管理）；菜单 9012 子账号管理；套餐 900001 去 100 用户管理/加 9012/补角色按钮 1008-1012；存量角色 900001/900002 同步；部门与管理员昵称术语收尾（V11 遗漏）。② 后端 `fawrs.scope` 包：UserScope 值对象（all/merchantIds/storeIds/visibleMerchantIds；**空集=不可见，空≠全部**）+ UserScopeService（任一角色 data_scope=1→全部，否则查授权表；Lambda/QueryWrapper 双版过滤、inSql 片段、403 校验、replaceScopes/grantMerchant/级联清理）。③ 全链接入：商家/门店/店员/销售单/退货单（inSql 按原单归属）/工作台/报表（ordersInRange 漏斗）/大屏（缓存键带 userId+storeMap 过滤）；详情越权 403；受限创建者新建商家自动授权。④ 功能权限落闸：企业侧 10 个控制器补 @SaCheckPermission 页级（SaToken 403「没有访问权限」）。⑤ 子账号 API `/fawrs/subuser/*`：page/detail/create/edit/status/password/delete/role-options/scope-tree；建人复用 SysUserService（挂企业默认部门），roleIds⊆本企业+授权目标有效性校验，admin 角色用户受保护（不可停用/删除/改角色）。⑥ 前端 `views/fawrs/subuser/index.vue`（列表+角色多选+商家-门店树勾选，全量角色提示范围=全部；提交过滤「商家已全选」冗余门店）。⑦ dev_seed 演示子账号 agent01/123456（角色「代理商」菜单=商家/门店/销售查询，scope=M001）。⑧ 测试：UserScopeTest 5 单测 + SubUserIntegrationTest 8 集成（全量/商家级/门店级/空范围/自动授权/主管理员保护/CRUD/越权校验）；**全量回归 132 绿**（business 41+demo-erp 5+admin 86）；OEM 种子重生成（V12 入序列，菜单/套餐验证）；8081 新 jar 冒烟通过（agent01 只见 M001/S001、计费 403、子账号页双行正确）。

> 进度（2026-10-08 凌晨）：**11.1b 平台子账号与代理商完成（模型与 11.1 同构向上复用一层）**。① V13 迁移（`V13__fawrs_platform_subuser.sql`，dev/test 已执行）：`user_tenant_scope`（uk 用户+企业租户，行属主=平台 000000）+ `platform_user_ext`（tenant_quota 开户配额：名下企业数上限，-1 不限，缺省 0 不可开）+ 菜单 9109 平台子账号。② `fawrs.scope` 包扩展：TenantScope 值对象（all/tenantIds/quota；空集=不可见；quotaReached=达上限）+ PlatformScopeService（**关键豁免：非平台上下文 current() 自动返回 unrestricted**，共享服务被租户侧调用天然安全；assertCanOpen/grantTenant 幂等/replaceScopes/saveQuota/quotaOf 缺省 0/级联清理）。③ 平台域全链接入：租户列表/计费流水/支付订单/运营报表按授权企业过滤（聚合 SQL selectMaps 版 QueryWrapper 过滤），开户配额校验+成功自动授权占 1 格，停用/改参/手动充值/通知重发/接收人/小程序代发 13 端点越权 403；平台 5 控制器补 @SaCheckPermission 类级闸（config/package→config、integration→config、notify→notify、wechatopen→wechatopen），PlatformTenantController 方法级 perms 拆分。④ 子账号 API `/fawrs/platform/subuser/*`（page/detail/create/edit/status/password/delete/role-options/tenant-options）：建人复用 SysUserService，roleIds⊆平台角色+拒分配超管角色，superadmin 角色用户受保护，tenant-options 跨租户 TenantHelper.ignore。⑤ 前端 `views/fawrs/platform/subuser.vue`（企业多选 filterable + 配额 el-input-number，全量角色提示范围=全部）。⑥ dev_seed 演示平台代理商 pagent01/123456（角色「平台代理商」菜单=9100/9101/9103/9104，scope=100001，quota=2）。⑦ 修语义坑：edit 传 tenantIds=null 不再清空企业授权（null=不改动，与 roleIds 对齐）。⑧ 测试：TenantScopeTest 5 单测 + PlatformSubUserIntegrationTest 7 集成（全量/隔离/越权 403/空范围/开户配额+自动授权+提额/主管理员保护/CRUD/入参校验）；**回归排障**：crudRoundTrip 全量跑偶发 500——锁侦缉（innodb_trx+INNODB STATUS 看门狗）定位为框架 `SysUserServiceImpl.insertUserRole` 的 delete(Spring 事务连接)+insertBatch(Db.saveBatch 独立批会话连接) 对同一行产生**跨连接自锁**（批插 dup-check 等待本事务 delete 标记，锁等 50s 超时）；两服务 edit 改模板单插重绑（同连接免疫）+拒分配超管角色。**全量回归 144 绿**（business 46+demo-erp 5+admin 93）；OEM 种子重生成（V13 入序列，9109 菜单验证）。

> 进度（2026-10-08）：**11.2 活码域建模完成**。① V14 迁移（`V14__fawrs_qrcode.sql`，dev/test 已执行）六表：`qrcode_activity`（状态 0草稿/1启用/2停用/3结束、领奖时间窗、reward_rule JSON[fixed/random]、per_user_limit、budget_limit/used_fen、merchant_scope CSV 空=全部、trace_config JSON、逻辑删）、`qrcode_batch`（批次号名称/源文件/成败计数/失败明细 JSON）、`qrcode_unique_code`（**unique_value 全表 uk**=条码+顺序号、seq_num 数值列续排取 max+1、seq_len 记录扩位后实际长度、状态 0未上报/1已上报/2已领奖、上报单号+时间、领奖人脱敏+金额+时间）、`qrcode_scan_log`（场景 store_report/claim、normal/abnormal+原因、扫码人类型+标识、IP/UA）、`qrcode_claim_log`（**success_uk 应用层防重键**：成功=唯一值/失败=F+随机串 → uk 保证同码成功态仅一条，放弃 MySQL 5.7 生成列方案[引用自增列受限]）、`qrcode_secret`（uk(tenant_id)，secret_enc AES 落库，version 轮换）。② `fawrs.qrcode` 包：6 实体（含状态/场景/通道常量）+6 mapper；`QrcodeSecretService`（ensure 幂等+uk 并发兜底重读、secretOf、rotate version+1；AES 复用 hutool，密钥走 `fawrs.integration.qrcode.secret-key` 新增配置组）。③ 测试 `QrcodeSchemaIntegrationTest` 4 例（TenantHelper.dynamic 租户隔离活动/码/密钥、跨租户同唯一值 uk 冲突、同码成功态仅一条+失败可多条、密钥生命周期含密文校验）；**全量回归 148 绿**（business 46+demo-erp 5+admin 97）；OEM 种子重生成（V14 入序列验证）。

> 进度（2026-10-08）：**11.3 Excel 导入生成完成**。① V15 菜单迁移（`V15__fawrs_qrcode_menu.sql`，dev/test 已执行）：菜单 9013 活码营销（fawrs:qrcode:list）+套餐 900001+存量角色 900001/900002 同步。② 后端 `fawrs.qrcode`：`QrcodeSignService`（sign=HMAC-SHA256(唯一值+activityId, 企业密钥)前 16 hex、常量时间比较、qrContent={claimBaseUrl}?c=&s=）、`QrcodeActivityService`（CRUD+状态机 0草稿→1启用⇄2停用→3终态；启用强校验时间窗+规则 JSON fixed/random 金额合法；仅草稿无码可删）、`QrcodeImportService`（Excel 列【条码/数量/序号长度/批次号名称】，按批次号分组建批次；**序号内存游标续排**（同窗多行同条码正确递推）；行级校验失败记 fail_detail 不阻断合法行；uk 冲突转友好「并发导入」提示；`formatSeq` 静态纯函数补零/超位扩位）、`QrcodeExportService`（zxing QR PNG 300x300 打包 zip 流式下载+码值 Excel 导出）、`QrcodeController`（/fawrs/qrcode/* 类级 perms 闸）。③ 依赖：zxing 3.5.3（core+javase）入根 pom 管理；`fawrs.integration.qrcode.claim-base-url` 新增（QR 内容域名，生产指向企业 H5）。④ 前端 `views/fawrs/qrcode/index.vue`（活动表格+规则/预算摘要+状态操作、新建/编辑对话框[元↔分换算+溯源开关]、导入对话框[说明+结果回显]、批次抽屉[QR 打包/码值导出走 proxy.download 带 token]）。⑤ dev_seed 演示：企业A 活动「夏季扫码领红包」启用+批次 B202610+3 码（条码 690000000001 序 1-3）。⑥ 测试：QrcodeCodecTest 4 单测（formatSeq 补零/扩位、sign 固定向量 461b934c…、verify 属性、qrContent）+ QrcodeImportIntegrationTest 6 集成（活动 CRUD 状态机/启用无窗拒绝/导入成败计数+zip 5 条目+导出非空/续排+扩位 9999→10000/B 租户隔离+itqr 无菜单 403/sign 属性）；**全量回归 158 绿**（business 50+demo-erp 5+admin 103）；OEM 种子重生成（V14/V15 入序列）。⑦ 坑：框架 Jackson LocalDateTime 走 `yyyy-MM-dd HH:mm:ss`（非 ISO-T）；fastexcel 注解包 `cn.idev.excel`。

| 11.0 | **组织模型重构（租户中性化）**：租户层去业务身份命名——全系统「批发商/厂家」结构身份收敛为「企业」（**界面显示名=企业**，添加租户=添加企业，RuoYi 租户管理改名企业管理；菜单/角色/套餐名/字典/文案/OEM 种子/文档）；**M4 独立厂家域删除**（factory_id 关联/厂家中心菜单/代充值链路下线），厂家看板/大屏并入租户视图（数据范围=全量商家即全域，复用 M2 租户大屏）；dev 种子重建 | 全量回归绿 + 身份走查（新模型） |
| 11.1b | **平台子账号与代理商**（插队，模型与 11.1 同构向上复用一层）：平台租户 000000 内建子账号，角色定功能（平台菜单）+用户定数据（user_tenant_scope 企业授权，空集=不可见）；开户配额 platform_user_ext.tenant_quota（名下企业数上限，-1 不限，缺省 0）；开户自动授权占 1 格；平台域跨租户查询/越权全链接入 | TenantScopeTest + PlatformSubUserIntegrationTest（隔离/越权/空范围/配额/自动授权/主管理员保护/CRUD/校验） |
| 11.1 | **子账号与数据范围**（模型已确认 2026-10-07，见下「11.1 设计」）：功能权限=框架角色-菜单（企业自建角色勾菜单，操作者菜单边界=套餐边界天然防越套餐；角色管理按钮 1008-1012 补入套餐）；数据范围=用户级授权表（**角色定功能、用户定数据**）；查询过滤+越权 403 | UserScopeService 单测矩阵 + SubUserIntegrationTest（两子账号互不可见/主账号全量/越权 403/自动授权/主管理员保护） |

> **11.1 设计（已和用户确认）**：
> - **模型**：① 三种业务账号（企业管理员/商家老板/门店店长）创建即自动获得范围内最大权限、可见性靠租户拦截器+FK 天然自洽（新增商家管理员自动可见、新增门店老板自动可见，无需勾选）；② 代理商/加盟商/批发商/员工=租户内 sys_user 子账号，角色（菜单）+用户级商家/门店数据范围双维授权；③ 不用 RuoYi 部门树镜像业务层级（双数据源漂移=越权温床、锚点 dept_id 与业务 merchant_id 不符、角色↔部门绑死无法同角色分管不同商家）。
> - **表（V12）**：`user_merchant_scope`(id/tenant_id/user_id/merchant_id/create_by/create_time, uk(user_id,merchant_id))、`user_store_scope`(同构 store_id)；走租户拦截器。语义：可见商家集=授权商家 ∪ 授权门店所属商家；订单/门店过滤=merchant_id IN 集 OR store_id IN 集；**空集=看不到（空≠全部）**。
> - **全部判定**：用户任一角色 data_scope=1 → 全部商家（企业管理员角色天然满足，框架开户角色 data_scope=1 已核实）；否则查授权表。
> - **功能权限落闸**：企业侧 fawrs 控制器补 @SaCheckPermission 页级 perms（原只靠前端隐藏按钮，子账号场景必须真拦截）。
> - **自洽规则**：受限子账号新建商家→自动授权给自己；商家/门店停用授权行保留（scope-tree 只列正常）；删除预留级联清理 mapper；拥有 admin 角色的用户受保护（子账号页不可停用/删除/降权）。
> - **子账号管理**：`/fawrs/subuser/*`（page/create/update/status/reset-password/delete/scope-tree），建人复用 SysUserService（挂企业默认部门），同事务写角色+scope；roleIds 校验⊆本企业角色。菜单 9012（fawrs:subuser:list）；套餐 900001 去掉 100 用户管理（统一子账号页建人，避免「框架页建人没范围=看不到数据」陷阱）+加 9012+角色按钮 1008-1012；存量角色 900001/900002 role_menu 同步。
> - **前端**：`views/fawrs/subuser/index.vue`（列表+对话框：基本信息/角色多选/商家-门店树勾选，角色含全量角色时提示范围=全部）+ `api/fawrs/subuser.ts`。
> - **dev_seed**：企业A 演示子账号 agent01/123456（演示角色「代理商」菜单=商家/门店/销售查询，scope=M001）。
> - **门店级数据范围**：一期直接做（user_store_scope 同步落地）。

> **11.1b 设计（已和用户确认 2026-10-07）**：
> - **模型**：与 11.1 完全同构，向上复用一层到平台租户 000000——角色定功能（平台菜单 9100-9110）+用户定数据（`user_tenant_scope` 企业授权表）；空集=看不到任何企业；「全部」由角色 data_scope=1 判定不落表。
> - **平台代理商**：允许开户（新增企业）；开户前置 `assertCanOpen` 配额校验（名下企业数=授权表行数，达 tenant_quota 上限拦截并提示联系平台管理员提额），开户成功自动授权给创建者占 1 格；配额缺省 0（安全方向），-1 不限。
> - **豁免**：`PlatformScopeService.current()` 在非平台上下文（企业租户侧共享服务调用）自动返回 unrestricted——租户侧由租户拦截器天然隔离，不可去掉此豁免。
> - **保护**：superadmin 角色用户不可停用/删除/改角色；禁止分配超管角色；roleIds⊆平台租户角色。
> - **表（V13）**：`user_tenant_scope`(id/tenant_id=000000/user_id/scoped_tenant_id/create_by/create_time, uk(user_id,scoped_tenant_id))、`platform_user_ext`(user_id pk/tenant_id/tenant_quota 默认 -1/审计列)。
> - **开户数量限制三种机制辨析**（答用户问）：① 厂家代充值=资金流（M4/M7 已随 11.0 删除），非数量限制；② 框架 `sys_tenant.account_count`=企业内账号名额（当前全 -1）；③ OEM 许可 tenantLimit=整部署企业总数上限（M6）；④ 11.1b tenant_quota=平台代理商个人名下企业数上限（本次新增）。
| 11.2 | **活码域建模**（V11）：qrcode_activity/qrcode_batch/qrcode_unique_code/scan_log/claim_log 五表 + 厂家级密钥（AES）+ uk 唯一值/成功领取唯一约束 | 迁移 + 租户隔离测试 |
| 11.3 | **Excel 导入生成**：列【条码/数量/序号长度/批次号名称】解析、序号 max+1 续排、超位自动扩位（XXXXX9999→XXXXX10000）、批次落库（总行数/成功/失败明细）；QR 生成（c+s 防伪 sign）+ zip 下载 + 码值 Excel 导出 | 单测（续排/扩位/sign 固定向量）+ 导入接口测试 |
> 进度（2026-10-08）：**11.4 扫码上报完成**。① V16 迁移（`V16__fawrs_qrcode_report.sql`，dev/test 已执行）：`sale_order_qrcode` 销售单-活码关联（order/item/code/unique_value 冗余，无 uk——同一码回滚后可随新单再上报各留一行历史，idx order/item/code）。② 后端：`QrcodeScanService`（扫码分流：普通条码直走商品快照；活码 URL 解析 c/s 参数→查码→企业密钥验签[码不存在与签名非法统一「无法验证的二维码，谨防假冒」不泄露码存在性]→状态检查[已领奖「谨防假冒/重复使用」/已上报重复报单警告]→scan_log 留痕[scene=store_report，正常+异常全记，扫码人身份+IP/UA]→按码的条码解析商品快照+qrcode.uniqueValue 回参）；`QrcodeReportService`（bindAndFlip 提交关联：按明细条码归集 uniqueValues，数量≠qty/同单重复/码不存在[跨租户]/条码不匹配 即整单回滚，**原子 UPDATE status='1' WHERE status='0'** 并发败即抛；rollback 退货回滚：按退货行 FIFO 挑「已上报」码翻回「未上报」清单号清时间，**已领奖码不动**[状态机 2 无回滚边]）。③ 接入点：`SaleSubmitBody.ItemInput.uniqueValues`+`SaleAssembler.mergeItems` 同步合并、`SaleService.submit` 明细落库后同事务翻码（requestId 幂等重放自然只翻一次）、`SaleReturnService.submitReturn` 部分退/作废同事务回滚、`POST /store-api/sale/scan` 端点（/resolve 保留兼容）、`QrcodeController` 补 scan-log 分页（企业可查异常留痕，防伪/防窜货数据资产）。④ uni-app 扫码页：活码 URL 粗判走服务端 `/scan` 分流、一物一码逐个入清单（去重提示/普通条码与活码商品互斥提示/活码商品数量以扫码为准禁步进器）、提交带 uniqueValues、「活码×N」徽标。⑤ 测试 `QrcodeReportIntegrationTest` 5 例：主链路（扫→重复扫只记录→提交翻 2 码→部分退回滚 1 码→作废全滚+关联行留历史）、防伪（篡改 sign/不存在码/跨租户码统一文案+3 条异常留痕）、状态拦截（已上报重复扫警告/已领奖再扫再报「谨防假冒/重复使用」）、提交校验四拒绝且码不动、幂等重放关联仅 1 行；**全量回归 163 绿**（business 50+demo-erp 5+admin 108）；OEM 种子重生成（V16 入序列）。

| 11.4 | **扫码上报**：门店端扫码分流（普通条码/OCR/活码 URL）+ scan_log 留痕 + 提交销售整单翻「已上报」+ 取消/作废/退货立即回滚「未上报」 | 集成测试（扫→报→翻→退→滚；已领奖再报异常文案） |
> 进度（2026-10-08）：**11.5 领奖落地 H5 完成**。① V17 迁移（`V17__fawrs_qrcode_wework.sql`，dev/test 已执行）：`qrcode_wework_bind` 企微绑定表（无 uk：同码可被多联系人添加，领奖校验+限领兜底）+ **修 V14 遗留坑**：`qrcode_claim_log.amount_fen/channel` 放宽可空（失败留痕无金额/通道，MP insert NOT_NULL 策略跳 null 字段曾触发 doesn't have a default value）。② 后端 `QrcodeLandingService`+`QrcodeLandingController`（免登录端点，security.excludes 放行 4 路径）：落地页 `GET /fawrs/qrcode/r`（TenantHelper.ignore 全局查码→码属企业密钥验签[码不存在与签名非法统一谨防假冒]→scene=claim 留痕→状态文案[未上报/已领奖于X领取/活动窗外]→**溯源展示**[trace_config 开关：品牌/商家/门店/上报时间，经 report_order_no 关联销售单]+**本码首次查询/已被查询N次提示**→已上报窗内渲染引导加企微按钮）；Mock 企微链路 `GET /wework/mock-add`（生成 wmock 随机 uid 绑定→欢迎语领奖链接）；领奖页 `GET /claim?uid=`（模拟企微 OAuth，预检通过给领取按钮）；领取 `POST /claim/do`（**企微绑定前置+四重校验**[已上报∧无成功领取∧活动窗内∧uid 未超限]+金额计算[fixed/random]+**预算原子扣减**[超限拒发]+**原子翻「已领奖」**[并发唯一胜者，败方预算补偿]+claim_log[成功 success_uk=唯一值/失败 F+随机串留痕]，Mock 通道单号 MOCK 前缀）。③ H5 渲染：品牌主题色头图+状态徽标+溯源卡+动作按钮（GET 链接/POST 表单），全程 HTML 转义。④ 测试 `QrcodeClaimIntegrationTest` 5 例：全链路（落地溯源→Mock加企微→领奖页→领取成功翻已领奖+claim_log→重复领取拦截成功仅一条）、落地页防伪与未上报文案+异常留痕、未加企微/超限拒绝不翻码、活动窗外拒绝、预算 100 分仅一单第二单已发完且已用额不回滚；**全量回归 168 绿**（business 50+demo-erp 5+admin 113）；OEM 种子重生成（V17 入序列）。

| 11.5 | **领奖落地 H5**：落地页（sign/状态校验 + 溯源展示 + 引导加企微）+ Mock 企微链路（加企微回调绑定、欢迎语推链接、企微 OAuth 领奖页） | Mock 集成测试（全链路状态翻转） |
> 进度（2026-10-08）：**11.6 红包发放与防重完成**。① V18 迁移（`V18__fawrs_wework_config.sql`，dev/test 已执行）：`tenant_wework_config` 租户级微信凭证（uk tenant_id；provider mock/wework；corpid、corp_secret_enc、mch_id、api_v3_key_enc AES 存储；contact_config_id/contact_qr_url「联系我」）+ 菜单 9014 企微凭证（perms fawrs:wework:config；套餐 900001+存量管理员角色同步，**子账号角色不同步**——PRD §18.10 子账号不可管租户级凭证）。② 后端：`TenantWeworkConfigService`（getByTenant ignore 跨上下文、maskedView 脱敏[密钥只回 has 布尔]、save upsert[secret 传空保持不变/wework 四要素必填]、ready 四要素判定、AES 复用 qrcode secret-key）；`fawrs.qrcode.gateway` 包——`RedpackGateway` 契约（channel()+sendRedpack[tenantId/externalUid 原文/amountFen/activityName→通道单号]）、`MockRedpackGateway`（MOCK 单号）、`WeworkRedpackGateway`（企微红包契约骨架：gettoken→sendworkredpack→错误码映射注释，真实调用待 11.7 演练，当前抛「契约先行」）、`RedpackService` 路由（wework 齐全→企微[未接入降级 Mock 告警]，否则 Mock）；`QrcodeLandingService.doClaim` 接入路由（发放异常→RedpackSendException 整事务回滚[码仍已上报/预算未扣]→控制器 catch 后 `recordSendFail` **独立事务**插失败 claim_log）；落地页引导升级（wework 就绪且 contact_qr_url 非空→真实「联系我」二维码+长按二维码文案，否则 Mock 按钮）。③ 管理 API `/fawrs/wework-config`（GET 脱敏/PUT 保存，类级 perms 闸）+ 前端 `views/fawrs/wework/config.vue`（通道单选/密钥 password 留空保持/就绪标签）。④ 测试 `QrcodeRedpackIntegrationTest` 2 例：配置全链（四要素不全拒绝/AES 不落明文可解密/脱敏视图/传空保持/路由 wework 齐全契约先行降级 Mock）+ **并发防重**（两线程同码同 uid 领取：成功 claim_log 仅 1 条、码只翻一次 100 分、预算只扣一份，原子翻码+成功唯一约束双兜底）；**全量回归 170 绿**（business 50+demo-erp 5+admin 115）。⑤ 顺修既有阻塞：recharge/billing/index.vue 三处悬空 v-else-if/v-else（11.0 重构残留）致 admin 构建失败，改 v-if/去属性恢复（与本任务无关的最小修复）。

| 11.6 | **红包发放与防重**：租户级微信凭证配置（企微 corpid/secret + 企业支付商户号，AES）+ 发放适配器（企微红包契约 + Mock）+ 四重校验 + claim_log + 并发防重（DB 唯一约束）| 契约测试 + 并发领取仅一单成功 |
| 11.7 | **真实凭证切换**：企业微信/微信支付《WECHAT-COM-MAPPING.md》契约 + CREDENTIALS.md 增补 + 通道核查扩展租户级检查 | 三步演练留证（留空→Mock→真链路） |
| 11.8 | **企微真实链路**：V19 补列（agent_id/回调Token/回调AESKey）+ WeworkApiClient（token 缓存/getuserinfo/欢迎语）+ 回调端点（URL 验证+add_external_contact）+ OAuth 领奖链路（snsapi_privateinfo 自动绑定）+ 落地页分级引导 | WeworkLinkIntegrationTest 4 例 + WeworkCryptoTest 3 例 |

| M12 | **小程序代发真实链路**：配置位（templateId/releaseApiBase/autoRelease）+ 代码管理 API 11 个（commit/submit_audit/release/undocodeaudit/get_qrcode/模板库等）+ ReleaseService Mock 状态机切真 + 审核事件驱动（weapp_audit_success/fail，可配自动发布）+ 撤销审核/体验码/审核状态/模板库管理端 | WechatOpenReleaseRealIntegrationTest 4 例（桩） |

| M13 | **演示模式**：sys_config 三键后台可配（off/readonly/reset+演示租户列表+重置时刻）+ 只读拦截器（演示租户写 403，admin/门店端双端）+ 每日自动重置（种子 SQL 自包含清+插，Redis 锁防重）+ 手动重置端点 + 页头横幅 | DemoModeIntegrationTest 2 例（租户缓存体系踩坑实录） |

| M13.1 | **平台演示账号**：demo/123456 平台只读账号（角色 pdemo 菜单无写按钮+数据范围限企业A/B）+ 账号级只读拦截（`fawrs.demo.readonly-users` 配置，独立于模式开关始终生效）+ 横幅 account 文案 | DemoModeIntegrationTest +1 例 |

| M14.1 | **租户到期闭环**：V22 两键配置（提醒天数/自动停用）+ 企业侧到期横幅（workbench/notice）+ 每小时巡检到期自动停用（走框架 updateTenantStatus 清 sys_tenant#30d 缓存，否则 30 天旧缓存仍可登录）+ 平台侧到期标记（计费页/看板） | TenantExpiryIntegrationTest 3 例（缓存坑留证） |
| M14.2 | **运营看板增强**：ops/stats 加扫码量（今日/累计）+近7日活跃企业+红包发放（笔数/金额）+即将到期企业表 | 同上 3 例含新指标断言 |
| M14.3 | **小程序隐私合规**：隐私政策页（pages/my/privacy）+我的入口+《PRIVACY.md》微信后台登记指引 | app build:h5 通过 |
| M14.5 | **企业角色管理修复**：V23 套餐+存量管理员角色补「菜单查询」按钮 1013（新增角色弹窗加载菜单树需 system:menu:query；只授按钮不放菜单管理页，树按角色过滤防越权） | permtest 实测 treeselect 200+全量回归绿 |
| M14.4 | **数据库每日备份**：deploy/backup.sh（单事务 mysqldump+gzip+30 天滚动，5.7 兼容）+DEPLOY §5.1 crontab | 本地实测 62 表 26K gz |

> 进度（2026-10-08）：**11.7 真实凭证切换完成（契约+核查+演练留证）**。① 《WECHAT-COM-MAPPING.md》契约文档：四接口映射（①加企微回调[add_external_contact 事件/URL 验证/AES 解密，端点待真实接入]、②绑定三方案[state 参数首选/welcome_code 兜底/unionid 打通]、③消息推送[欢迎语 send_welcome_msg/add_msg_task/access_token 缓存策略]、④红包发放[企业红包 sendworkredpack 首选+商家转账到零钱 v3 备选，mch_billno 幂等键/错误码映射]）+ 7 项待真实账号确认清单 + 三步演练脚本。② CREDENTIALS.md 增补「§6 企业微信/企业支付（租户级）」：与平台级凭证区别（企业出资/私域归企业）、AES 入库配置入口、回调登记位、通道核查用法、上线清单引用。③ 通道核查扩展租户级：`IntegrationCheckService.checkTenantWework(tenantId)`（无配置/provider=mock→OK 模拟降级说明；wework 四要素不全→501 指明缺项；齐全→OK 契约先行说明），`/fawrs/platform/integration/check` 加 tenantId 可选参。④ 测试：`IntegrationCheckIntegrationTest.tenantWeworkCheck`（留空 Mock OK→假 wework OK 契约先行，try/finally 清配置防污染）；**全量回归 173 绿**（business 50+demo-erp 5+admin 118）。⑤ 三步演练留证：留空→Mock 核查 OK；假 wework 四要素→核查 OK 契约先行+领奖链路降级 Mock 发放成功（WARN 日志）；真链路=待真实凭证（文档 §6 脚本与验收口径）。

> 进度（2026-10-08）：**11.8 企微真实链路完成（部署前最后一公里）**。① V19 迁移（`V19__fawrs_wework_callback.sql`，dev/test 已执行）：`tenant_wework_config` 补 `agent_id`（自建应用 agentid，OAuth 必需）、`callback_token`、`callback_aes_key_enc`（回调 EncodingAESKey，AES 存储）；**消息链路五要素**=corpid+secret+agentid+回调Token+回调AESKey（msgReady），**红包四要素**=corpid+secret+商户号+APIv3（ready），双 ready 分级。② `WeworkApiClient`（hutool 仿 WechatOpenApiClient）：accessToken Redis 缓存（TTL 7000s，42001/40014 强制重取重试一次）、getuserinfo（OAuth code→external_userid/userid）、sendWelcomeText（欢迎语）；apiBase 走 `fawrs.integration.qrcode.wework-api-base`（默认官方，测试可桩）。③ 回调端点 `/fawrs/qrcode/wework/callback?tenantId=X`：GET URL 验证（验签+echostr 解密原样返回）、POST 事件（复用 M7 WXBizMsgCrypt[receiveid=corpid]→add_external_contact→sendWelcomeText 欢迎语[合规无诱导]，异常也应答 success 防重推）。④ OAuth 领奖链路：领奖页无 uid 且 msgReady→302 企微授权（snsapi_privateinfo+agentid，state=c.s）→ `/fawrs/qrcode/wework/oauth` 回跳（getuserinfo→external_userid 空=成员拒绝→**自动绑定**码↔external_userid[幂等]→领奖页）；落地页分级（msgReady+企微 UA→「点击领取奖励」直达按钮 / msgReady+contactQrUrl→「联系我」二维码 / 否则 Mock 按钮）。⑤ 配置页补 agentid/回调Token/回调AESKey 字段+就绪标签分级；通道核查分级消息（消息链路就绪否+红包通道凭证齐全否[真实 sendworkredpack 待商户号实测，当前降级 Mock]）。⑥ 测试：`WeworkCryptoTest` 3 例（加解密往返/验签拒绝/xmlValue）+ `WeworkLinkIntegrationTest` 4 例（JDK HttpServer 桩 18099：回调 URL 验证 echostr 还原+错签名拒、回调事件欢迎语+token 只取一次、OAuth 全链[企微 UA 落地页直达→claim 302→回跳自动绑定→领取成功翻已领奖]、微信 UA 显示联系我二维码）；**全量回归 178 绿**（business 53+demo-erp 5+admin 120）。⑦ 红包发放 `WeworkRedpackGateway` 仍契约先行降级 Mock——测试企微大概率无企业支付资质，真实 sendworkredpack 待商户号材料到位实现（mapping §4 契约已备）。

> 进度（2026-10-08）：**M12 小程序代发真实链路完成**。① 配置位（`fawrs.integration.mp.wechat` 补 4 键）：`templateId`（模板库模板 ID）、`templateDesc`（版本描述，{version} 占位）、`releaseApiBase`（ext.json 注入服务端地址，替代硬编码占位域）、`autoRelease`（审核通过自动发布，默认 false 人工发布）。② `WechatOpenApiClient` 代码管理 API 11 个（统一 wxaPostWithToken errcode 检查）：commit（模板+ext.json 上传）、get_qrcode（体验码 PNG 二进制，JSON 错误头检测）、get_category/get_page（提审 item_list 组装）、submit_audit（→auditid）、get_auditstatus（0成功1驳回2审核中3队列4撤回）、undocodeaudit、release、modify_domain（代设合法域）、gettemplatedraftlist/gettemplatelist（component token 平台模板管理）。③ `ReleaseService` 状态机切真：`codemgmtReady()`=provider=wechat 且 templateId 已配；commitDraft 真调 commit（draftId=REAL-版本号）、submitAudit 真调（item_list=get_page 首页+get_category 第一项容错，auditId 存真实）、publish 真调 release、新增 undoAudit（撤销→draft 清 auditId）、handleAuditEvent（按 appid 定位租户 auditing 单：success→autoRelease 自动发布/否则待人工，fail→rejected 带原因）；未就绪保留 Mock 状态机。④ 事件分发：NotifyController 解出 weapp_audit_success/fail → ReleaseService.handleAuditEvent（无循环依赖）。⑤ 管理端 5 新端点：undo-audit/qrcode(base64 PNG)/audit-status(实时查微信)/templates(模板库+草稿箱核对)/均有 codemgmtReady 降级说明；前端代发页补撤销审核/体验码弹窗/审核状态/模板库按钮。⑥ 通道核查 wechatopen 项补「代发代码管理就绪/Mock 降级（templateId 未配）」。⑦ 测试 `WechatOpenReleaseRealIntegrationTest` 4 例（桩 wxa/* 全端点+请求体断言）：真实全链（commit ext_json 注入 tenantId/releaseApiBase/品牌→item_list 类目→审核通过事件停 auditing→人工 release）、驳回事件 rejected 透传原因+可重提、撤销审核、autoRelease 自动发布；**全量回归 182 绿**（business 53+demo-erp 5+admin 124）。⑧ 模板物料仍是人工步（微信限制）：`pnpm build:mp-weixin` 产物用微信开发者工具上传第三方平台草稿箱→添加模板库得 template_id 配入 yml。

> 进度（2026-10-11）：**M13 演示模式完成（后台可配置三态，A/B 方案兼得）**。① V20 迁移：sys_config 三键（`fawrs.demo.mode`=off/readonly/reset、`fawrs.demo.tenants`=100001,100002、`fawrs.demo.reset-time`=04:00，config_id 900001-900003，后台「系统管理→参数设置」可改）。② `DemoModeService`：平台级参数读取**自管缓存**（global: 前缀 30s TTL）——踩坑实录：sys_config 带 tenant_id（平台行 000000），框架 @Cacheable 走 TenantSpringCacheManager 按租户隔离缓存前缀，跨租户请求查到空行且配置变更刷新不到；改为直查库（TenantHelper.ignore 跳 SQL 租户条件）+ global 缓存（变更 30s 内全平台生效）。③ `DemoReadonlyInterceptor`：readonly 模式演示租户写请求（非 GET/HEAD/OPTIONS，豁免 auth/captcha）一律 403 文案，admin/门店端双端生效（LoginHelper.getTenantId 经 JWT extra，StoreLoginUser 同体系）。④ `DemoResetService`：每分钟巡检（reset 模式+到点+今日未重置）→ 执行 ClassPath 种子 `sql/fawrs-demo-seed.sql`（dev 库演示基线导出自包含：37 条清理 DELETE + 98 条基线 INSERT，qrcode_secret INSERT IGNORE 保已打印二维码有效），JdbcTemplate 原生执行绕过租户插件，ScriptUtils 解析，事务+Redis SETNX 锁防多实例，last-reset-date 防当日重复；手动重置 `POST /fawrs/platform/demo/reset`（仅 000000）。⑤ 横幅：`GET /fawrs/demo/info`（当前租户演示标记+模式+文案）+ admin layout el-alert（只读=warning/重置=info）。⑥ 测试 `DemoModeIntegrationTest` 2 例：readonly 全链（GET 放/写 403/门店端拦/平台租户豁免/off 恢复）+ reset 全链（造脏→重置→商家/销售单/码/预算/余额回基线→平台手动重置端点）；种子污染治理（测试库 csa/csb 持久行不可清，AfterEach 仅清 qrcode 域 7 表）；**全量回归 184 绿**（business 53+demo-erp 5+admin 126）。

> 进度（2026-10-11）：**M13.1 平台演示账号完成（admin 超管不进演示，另设 demo 只读号）**。① V21 迁移（`V21__fawrs_demo_platform_account.sql`，dev/test 已执行）：角色 `pdemo`（role_id=900021，data_scope=2 自定义范围，菜单=9100 平台目录全子菜单+121 租户+122 套餐，**不勾任何写按钮**）；账号 `demo/123456`（user_id=900021，tenant 000000）；`platform_user_ext` quota=0；`user_tenant_scope` 两行（→100001/100002）；sys_config `fawrs.demo.readonly-users`=demo（config_id 900004）。② 设计分工：**角色管「看得见什么」**（菜单+数据范围），**配置+拦截器管「能不能改」**（RuoYi perms 是类级闸，读写同一权限字符，角色无法单独表达只读）；`DemoReadonlyInterceptor` 账号级分支独立于 mode 开关始终生效（文案「演示账号为只读」），`DemoController.info()` 加 account 分支（范围：演示企业A/B）。③ 测试 `DemoModeIntegrationTest.platformDemoAccount`：off 模式下 demo 登录→info 横幅 account 文案→租户列表仅 A/B→越界访问企业C 403→写请求 403→admin 同操作 200；**全量回归 185 绿**（business 53+demo-erp 5+admin 127）。

> 进度（2026-10-13）：**M14 运营四件套完成（到期闭环/看板增强/隐私合规/备份脚本）**。① M14.1 到期闭环：V22 迁移（`V22__fawrs_tenant_expiry.sql`，dev/test 已执行）两键 `fawrs.tenant.expiry-remind-days`=7、`fawrs.tenant.expiry-auto-disable`=1；`TenantExpiryService`——企业侧 `/fawrs/workbench/notice`（剩余天数+文案，admin layout 红色横幅，平台租户/无到期不显示）、每小时巡检到期企业自动停用（**踩坑留证：必须走框架 `sysTenantService.updateTenantStatus` 带 @CacheEvict，最初直改库导致 `sys_tenant#30d` 缓存 30 天旧值，停用后登录仍通**；框架 checkTenant 另有 tenant.expired 到期拦截兜底）、平台侧「即将到期」（30 天内 top10 升序）；前端租户计费页加「到期」列（已过期红/7 天内橙/长期灰）。② M14.2 看板增强：ops/stats 加 totalScans/todayScans/activeTenants7d（COUNT DISTINCT tenant_id 近7日扫码）/totalClaims/totalClaimedYuan（claim_log status=0 求和 amount_fen 转元）/expiringTenants；ops.vue 12 卡片+即将到期表格。③ M14.3 隐私合规：app `pages/my/privacy` 静态政策页+「我的」入口+pages.json 注册；`docs/PRIVACY.md` 微信后台《用户隐私保护指引》登记指引（摄像头/账号/设备/存储四项如实勾选表）+代开发模式 setprivacysetting 提醒。④ M14.4 备份：`deploy/backup.sh`（single-transaction mysqldump+gzip+KEEP_DAYS=30 滚动清理，**坑：--column-statistics=0 是 8 客户端参数，5.7 客户端不认识，改 FAWRS_DUMP_EXTRA_OPTS 可选注入**）；DEPLOY.md §5.1 crontab+环境变量+异地双保险建议；本地实测 62 表 26K gz 成功。⑤ 测试 `TenantExpiryIntegrationTest` 3 例：提醒全链（5 天提醒/30 天不提醒/平台不提醒）+巡检停用（昨天到期→status=1→登录 403 tenant.blocked）+看板新指标（键存在+累计>=今日+即将到期含造数行）；**全量回归 188 绿**。⑥ 测试环境治理两坑留证：a) `fawrs-platform-subuser-clean.sql` 曾 `delete from user_tenant_scope/platform_user_ext` 全表清，误伤 V21 pdemo 范围行致 DemoModeIntegrationTest 跨运行失败——改按 itpag%/itp企业% 范围删 + DemoModeIntegrationTest @BeforeEach 自愈补齐；b) sale-seed/clean 原生 SQL 改 sys_tenant 不过框架缓存，`sys_tenant#30d` Redis 缓存（**测试 db1≠开发 db0**，排障时 hdel 打错库）把 status='1' 存 30 天，后续 csb 登录「租户已禁用」——TenantExpiryIntegrationTest @AfterEach 逐方法 evict。

**M11 验收**：Excel 导入生成码 → QR 下载 → 店员扫码报销售 → 码翻已上报 → 顾客 H5 溯源 → 加企微 → 收链接 → 领取成功翻已领奖；防重/防伪/回滚全过；子账号范围隔离正确；组织重构（租户中性化）后全量回归绿。

## 4. 测试与质量门槛（Definition of Done）

1. 每个任务：实现 + 对应自动化测试**真实运行通过**（附运行输出证据）。
2. 里程碑收尾：`mvn verify` 全绿 + 前端构建通过 + 关键链路端到端脚本通过。
3. SQL 全量兼容 MySQL 5.7（集成测试直连 MySQL 5.7 测试库，独立 schema）。
4. 多租户隔离、计费一致性、幂等三类测试为硬性门槛，不绿不交付。

## 5. 交付物清单（最终）

- 代码：`server/` `admin/` `app/` `screen/` `h5pay/` `demo-erp/` `deploy/`
- 文档：PRD、本计划、API 接口文档、ERP 对接标准接口文档、数据库字典、部署手册、联调清单（凭证类）
- 测试：自动化测试套件 + 各里程碑测试报告

### M15 登录与开户体验优化（2026-11-15）

- V23 补齐企业管理员新增角色所需的菜单查询按钮权限；V24 开户自动创建运营管理、财务管理、代管账号三种默认角色，存量企业幂等补齐。
- 登录取消企业下拉枚举，账号唯一时按账号反查企业；历史重名数据仍可手工输入企业编号。
- V25 账号命名：企业管理员 `前缀@企业编号`（默认 admin、开户可改）、企业员工 `前缀@企业编号`、商家老板 `前缀@商家编号`；表单只填前缀并预览后缀，老账号不改名、老商家仍可编码登录，新商家编号至少 5 位。
- 商家 `code` 与 `username` 分离，避免业务编号和登录账号互相绑定；`AuthController` 反查后将企业编号写回密码登录报文，确保认证策略收到完整上下文。
- 平台/OEM 账号仅承担自营商家及合作企业开户、套餐、计费与授权；合作企业内部经营不默认开放，确需代管须单独授权并审计，不引入全局统一身份改造。
- 核心集成测试覆盖开户命名+免选企业登录、员工命名+登录、商家命名+门店端登录；执行生产升级前需先运行 V23/V24/V25，再替换 jar 与前端产物并强刷浏览器。
- 全量回归 189 绿（business 53 + demo-erp 5 + admin 131）；V24 额外完成空库导入和二次迁移续号验证（3 企业 9 默认角色、51 角色菜单、0 主键冲突），OEM 种子已从空库重建至 V25。
