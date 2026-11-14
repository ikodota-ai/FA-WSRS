# FA-WSRS 测试与部署上线计划

> 版本：v1.0（2026-10-07）　适用：自营平台生产上线（OEM 交付走 OEM-INSTALL.md）
> 配套文档：DEPLOY.md（操作手册）/ GO-LIVE-CHECKLIST.md（通道切换演练）/ CREDENTIALS.md（凭证申请）/ PERF-REPORT.md（性能基线）
> 本计划只排顺序与核对点，具体操作命令一律以 DEPLOY.md 为准。

## 0. 总览

```
T-4周        T-3周        T-2周        T-1周        T日         T+1周
├─ 外部依赖先行（备案/审核，周期长必须最早动）
├─ T1 自动化基线 ─┬─ T2 生产模式本地演练
│                └─ T3 预发环境六身份走查 ─ T5 性能 ─ T6 安全 ─ T7 备份恢复
├─ D1-D4 预发部署（DEPLOY.md 全流程预演一遍）
├─ 阶段A：mock 主链路上线（可先上）→ 灰度 1 个批发商
└─ 阶段B/C：凭证到位 → 通道逐一切真 → 小程序代发
```

**三条铁律**：
1. **生产禁止 `PAY_PROVIDER=mock`**——mock 充值会自动到账等于白送钱；凭证未到位用 `disabled` + 平台手工充值（`/fawrs/platform/tenant` 手工记账）。
2. **生产禁止 `ERP_PROVIDER=demo`**——未配置租户的单据会"推送成功"到空气；用 `disabled`，租户配好自家 ERP 再启用。
3. **小程序 request 域名必须 ICP 备案 + HTTPS**——备案 7~20 个工作日，是所有事项里周期最长的外部依赖，第一天就要启动。

## 1. 外部依赖先行（T-4 周启动，按周期排序）

| # | 事项 | 周期估计 | 不到位的降级策略 |
|---|---|---|---|
| 1 | 域名注册 + **ICP 备案** | 7~20 工作日 ⚠️最长 | 无备案小程序无法上线；H5 门店端可先用 |
| 2 | SSL 证书（阿里云免费 DV 即可） | 即时~1 天 | 无替代，必须 |
| 3 | 微信第三方平台 + **全网发布**（材料见 GO-LIVE-CHECKLIST §5） | 审核 3~7 工作日 | 小程序走 H5 过渡；或先申请普通小程序手工发布 |
| 4 | 微信支付商户号（V3） | 3~7 工作日 | 支付 disabled + 平台手工充值记账 |
| 5 | 微信服务号（模板消息，欠费/充值提醒） | 认证 3~5 工作日 | 通知 mock（只写日志）→ 批发商后台公告替代 |
| 6 | 阿里云短信签名+模板审核 | 1~3 工作日 | 同上 |
| 7 | 百度 OCR 凭证（吊牌识别） | 即时~1 天 | OCR mock（识别结果为演示数据）→ 门店手动录码 |
| 8 | 阿里云 OSS bucket | 即时 | STORAGE_PROVIDER=local（本地磁盘 + backup.sh 覆盖） |
| 9 | 阿里云资源采购：ECS 2C4G×1、RDS MySQL 5.7（≥2C4G）、Redis（初期可 ECS 本地） | 即时 | 无替代 |

## 2. 测试计划（上线质量门，全绿才进部署）

### T1 自动化基线（每次发版必跑）
- `cd server && mvn -P dev test -DskipTests=false` → **当前基线 122 全绿**（fawrs-business 36 + demo-erp 5 + ruoyi-admin 81）；任何新改动合并前重跑，不允许带病发版。
- admin 构建：`cd admin && npm run build:prod` 零报错；门店端：`cd app && npm run build:h5 && npm run build:mp-weixin` 零报错。

### T2 生产模式本地演练（半天）
目的：验证 prod profile + .env 宽松绑定注入路径（与 systemd 上线方式完全一致）：
- 建 `/tmp/fawrs-prod-drill/.env`（照 deploy/.env.example），`java -jar ruoyi-admin.jar --spring.profiles.active=prod` 同一 .env 启动冒烟；
- 必查：数据源键 `SPRING_DATASOURCE_DYNAMIC_DATASOURCE_MASTER_*` 生效（写错键静默连错库的老坑）；Redis 连接；**关闭若依原版监控组件**：`SNAIL_JOB_ENABLED=false`、`SPRING_BOOT_ADMIN_CLIENT_ENABLED=false`（application-prod.yml 原版默认开，生产无服务端会刷错日志）；SSE 欢迎语/品牌标题为自营品牌。

### T3 预发环境六身份走查（1 天，核心验收）
预发环境按 §4 Runbook 完整装一遍后，按下表逐身份走查（账号现场开户创建，不用 dev_seed）：

| 身份 | 走查场景 | 通过标准 |
|---|---|---|
| 平台 admin | 建批发商租户（开户）→ 套餐/计费配置 → 手工充值 → 通知接收人配置 → 集成通道核查 | `/fawrs/platform/integration/check` 五通道状态与预期一致（mock/disabled/501 均算已知状态） |
| 批发商 csa | 建商家 → 建门店（编码全局唯一校验）→ 建商品 → ERP 对接页配置保存+测试查询 → 报表/大屏查看 | 门店编码重复报错；ERP 页五步流程可走通 |
| 厂家 fadmin | 平台侧厂家管理开户 → 厂家中心看板/关联批发商/大屏 | 只见名下数据（TenantHelper 范围正确） |
| 商家（老板） | 商家账号登录 → 多店汇总 → 单据只读 | 无写操作入口 |
| 门店 S001 | 登录 → 扫码/手动录码报单 → OCR 拍照报单 → 退货 → 营业员管理 | 报单后批发商端实时可见；退货回落正确 |
| 店员 | 店员身份登录 → 报单自动归属本人 + 协作多选 → 查本店单据 | 单据归属店员正确 |

### T4 通道切换演练（每通道三步法）
按 GO-LIVE-CHECKLIST.md 复跑：① 凭证留空 → 501 指明缺键；② mock 全绿；③ 真凭证绿。`deploy/channel-check.py` 出具五通道报告存档。**真凭证未到的通道记录为「阶段B 待办」**，不阻塞阶段A 上线。

### T5 性能验证（半天）
- `deploy/perf-test.py` 对预发环境跑基线，对比 PERF-REPORT.md（报单/查单/报表 P95 不退化 20% 以上）；
- 大屏实测：新开单 5 秒内大屏闪点（Redis 缓存周期内）；
- ERP 推送异步性实测：demo-erp 停掉 → 报单不阻塞、补偿任务 60s 内重推（ErpCompensationJob）。

### T6 安全基线（半天，清单逐项打勾）
- [ ] 平台 admin 默认密码已改（种子 admin/admin123 → 强密码）；sys 演示账号=0（生产不导 dev_seed）
- [ ] AppSecret/支付密钥等只进 .env，不进仓库/日志；ERP 配置接口无明文回显（既有测试保障）
- [ ] Redis 仅监听 127.0.0.1；RDS 白名单只放 ECS 内网 IP；安全组只开 22/80/443
- [ ] swagger/knife4j 生产关闭；actuator 不暴露；`SNAIL_JOB_ENABLED=false`、`SPRING_BOOT_ADMIN_CLIENT_ENABLED=false`
- [ ] Nginx 强制 HTTPS（80 跳转 443）；`client_max_body_size` ≥10m（OCR 拍照上传）
- [ ] 数据库账号最小权限（应用账号只对 fawrs 库 DDL/DML，不用 root）

### T7 数据迁移与备份恢复演练（半天）
- 空库顺序导入 V1→V10（**不导 dev_seed.sql、不导 fawrs-oem-seed.sql**——那是 OEM 用）→ 走 T3 开户主链路验证；
- `deploy/backup.sh` 跑一次 → 把备份恢复到另一个空库 → 启动应用指向恢复库 → 登录查单验证。**没做过恢复演练的备份等于没有备份。**

### T8 小程序验证（凭证/备案依赖，可后置到阶段C）
- 微信开发者工具开「设置→安全设置→服务端口」→ 导入 `app/dist/build/mp-weixin`（无 appid 选测试号）→ 模拟器+真机走：登录 S001 → uni.scanCode 扫码报单 → OCR 拍照 → 查单退货；
- 上传为开发小程序 → 第三方平台添加为模板 → 全网发布 → 租户扫码授权 → 平台代发页跑通「品牌→授权→发布」全流程（M5/M7 链路已就绪）；
- 小程序后台配置 request 合法域名（备案域名 + HTTPS）。

### T9 OEM 演练（可选，代理商交付前）
按 OEM-INSTALL.md 在干净目录+空库复跑一次（M6 已验证过一轮，发版有改动时复跑）。

## 3. 部署架构（起步单机，预留扩展）

```
                ┌─────────────── ECS（2C4G 起步）───────────────┐
  用户/门店 ──► │ Nginx 443（admin 静态 / store-h5 / api 反代）  │
   HTTPS        │   └─► ruoyi-admin.jar :8081（systemd，prod）  │
                │ Redis 127.0.0.1 :6379                         │
                └──────────────┬────────────────────────────────┘
                               │ 内网
                    RDS MySQL 5.7（utf8mb4，自动备份）
                    OSS（凭证到位后；初期本地 /opt/fawrs/upload）
```

- 安全组：入站仅 22（限办公 IP）/80/443；出站不限；
- 目录：`/opt/fawrs/{server,admin,store-h5,upload,backup,logs}`，部署用户 fawrs 非 root；
- 扩展路径：单机→（Redis 拆云）→（jar 双实例 + SLB）→（RDS 只读实例），应用无状态可直接扩。

## 4. 部署 Runbook（顺序 + 核对点；命令以 DEPLOY.md 为准）

| 步骤 | 内容 | 核对点 |
|---|---|---|
| D1 | 资源初始化：RDS 建库 utf8mb4 + 应用账号、ECS 装 JDK17+/Redis、目录与用户 | DEPLOY §2；Redis 确认 bind 127.0.0.1 |
| D2 | 本地产物构建：`mvn -P dev -pl ruoyi-admin,demo-erp -am package -DskipTests=true` + admin `build:prod` + app `build:h5`（自营品牌走 `deploy/brand-pack.sh` 注入 VITE_*） | brand-check 无 RuoYi/博翔残留（如已换品牌） |
| D3 | 上传 + `.env`（§1 决策的 provider 值）+ systemd 启动 + Nginx + SSL | DEPLOY §3/§4；`curl localhost:8081` 返回自营欢迎语 |
| D4 | 数据初始化：V1→V10 迁移 | 表数与迁移日志核对；**无演示数据** |
| D5 | 平台初始化：改 admin 密码 → 建首个批发商 → 计费套餐 →（可选）厂家开户 | T3 表前四行 |
| D6 | 冒烟：六身份关键路径各走一单 + channel-check.py 报告 | 全部绿 → 进灰度 |
| D7 | 灰度：选 1 个真实批发商试点，观察 1 周（§6 指标） | 达标 → 正式招商 |

## 5. 分阶段上线策略

| 阶段 | 通道状态（.env provider） | 前置条件 | 说明 |
|---|---|---|---|
| **A：主链路先行** | PAY=disabled（手工充值）、ERP=disabled（租户可自配）、SMS/MP=mock、OCR=mock、STORAGE=local | T1-T7 全绿 | 核心报销售/退货/报表/大屏/计费记账全部可用；门店端走 **H5**（手动录码+OCR 拍照） |
| **B：通道切真** | 按凭证到位逐个切：OCR→baidu、SMS→aliyun、MP→wechat、PAY→wechat、STORAGE→oss | 每通道 GO-LIVE-CHECKLIST 三步证据 | 每切一个通道跑一次 channel-check.py 存档 |
| **C：小程序代发** | WECHATOPEN=wechat（真实第三方平台） | 备案+全网发布通过+T8 完成 | 租户扫码授权 → 平台代发；H5 保留为备用入口 |

## 6. 灰度指标与回滚

- **灰度观察指标（1 周）**：报单成功率 ≥99.5%；ERP 推送 success 率（补偿后）≥99%；欠费/充值提醒触达留痕正常；日均错误日志（ERROR）<50 条且无可归因缺陷；备份每日生成且恢复演练过 1 次。
- **回滚预案**：jar 保留当前+上一版本双份（systemd 指旧包 + restart 即回滚，分钟级）；DB 结构变更只增不删（新增列/表可随旧版代码共存）；若迁移出错，用 backup.sh 最近备份整库恢复（RPO ≤24h，灰度期可接受；正式后升级 RDS 按时间点恢复 RPO≤5min）。

## 7. 上线后运维（cron 三件套 + 巡检）

| 项 | 频率 | 内容 |
|---|---|---|
| backup.sh | 每日 02:00 | mysqldump 全库 + upload 目录，保留 14 天（RDS 自身备份另算） |
| log-alert.sh | 每 5 分钟 | ERROR 日志阈值告警（webhook/邮件） |
| channel-check.py | 每日 09:00 | 五通道状态巡检，FAIL 告警（支付/通知通道掉线最早发现） |
| 月度巡检 | 每月 | 磁盘/慢查询/erp_sync_log 失败堆积/许可到期（OEM）/备份恢复抽查 |

升级流程：DEPLOY.md §7（本地全量回归 → 备份 → 替换 jar → restart → 冒烟 → 观察 30 分钟）。

## 8. 风险登记册

| 风险 | 影响 | 缓解 |
|---|---|---|
| ICP 备案延迟 | 小程序 C 阶段延期 | T-4 周第一天启动；H5 门店端过渡 |
| 微信审核驳回（全网发布/商户号/模板） | B/C 阶段延期 | GO-LIVE-CHECKLIST §5 材料预检；预留 2 轮审核时间 |
| 支付 mock 误上生产 | 资金损失（充值自动到账） | **铁律1**；.env 复核纳入 D3 核对点；channel-check.py 会报 provider=mock |
| MySQL 5.7 已 EOL | 长期维护风险 | 本期按 PRD 定 5.7（RDS 兼容已验证）；v2 规划升 8.0（SQL 写法已避开 5.7 特有语法） |
| 单机 SPOF | 可用性 | systemd 自动拉起 + RDS 高可用版；业务量上来后按 §3 扩展路径 |
| 凭证明文外泄 | 安全 | 只进 .env（600 权限 fawrs 用户）；仓库零凭证；定期轮换 |

## 9. Go / No-Go 上线签字表

| # | 检查项 | 状态 |
|---|---|---|
| 1 | T1 全量回归 122+ 绿、三端构建零报错 | ☐ |
| 2 | T3 六身份走查表全部通过（预发环境） | ☐ |
| 3 | T5 性能基线对比无退化、大屏 5s 闪点 | ☐ |
| 4 | T6 安全清单逐项打勾（含 admin 改密、监控组件关闭） | ☐ |
| 5 | T7 备份恢复演练成功一次 | ☐ |
| 6 | .env 五 provider 值与 §5 阶段A 一致（**无 PAY=mock、无 ERP=demo**） | ☐ |
| 7 | 备份/告警/巡检 cron 三件套已配并各跑过一次 | ☐ |
| 8 | 回滚包（上一版 jar + 备份点）就位 | ☐ |
| 9 | 阶段B/C 待办通道已登记（GO-LIVE-CHECKLIST 复跑计划） | ☐ |
| 10 | 试点批发商已沟通，灰度观察指标已告知 | ☐ |
