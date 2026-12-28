# FA-WSRS 部署手册（可复现上线）

> 目标：一台阿里云 ECS（2C4G 起）+ RDS MySQL 5.7，30 分钟完成生产上线。不用 Docker：jar + systemd + Nginx 单域名分路径反代。

## 1. 资源清单

| 资源 | 规格 | 说明 |
|---|---|---|
| ECS | 2C4G / CentOS 7+ 或 Alibaba Cloud Linux 3 | 跑后端 jar + Redis + Nginx |
| RDS MySQL | 5.7（utf8mb4） | 业务库 `fawrs`；**必须 utf8mb4**（RDS 默认即 utf8mb4，自建注意） |
| Redis | ECS 本地 7.x（无密码监听 127.0.0.1）或云 Redis | 会话/缓存/幂等键 |
| OSS | 标准存储 bucket | OCR 原图/商品图（开发期可本地磁盘） |
| 域名+证书 | fawrs.example.com | Nginx TLS 终止 |

## 2. 初始化（一次性）

```bash
# 2.1 安装 JDK 17+
yum install -y java-17-openjdk-devel

# 2.2 安装并启动 Redis（仅监听本地）
yum install -y redis && systemctl enable --now redis
# 确认 bind 127.0.0.1，无 requirepass（或配置后同步到应用）

# 2.3 RDS：建库 + 导入
mysql -h rm-xxx.mysql.rds.aliyuncs.com -ufawrs -p --default-character-set=utf8mb4
  CREATE DATABASE fawrs DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
# 推荐：OEM 种子一把导入（框架+全部 V1-V36 迁移+裁剪后干净基线，无演示账号/演示租户）
mysql -h rm-xxx -ufawrs -p --default-character-set=utf8mb4 fawrs < server/script/sql/fawrs/fawrs-oem-seed.sql
# 种子含 admin/admin123（框架默认），上线后第一件事改密；平台公司名在「企业管理/部门管理」改为自有公司

# 2.4 部署用户与目录
useradd -r fawrs
mkdir -p /opt/fawrs/{server/config,admin/dist,app-h5,backup} && chown -R fawrs:fawrs /opt/fawrs
```

## 3. 后端

```bash
# 3.1 本地产物上传
scp server/ruoyi-admin/target/ruoyi-admin.jar fawrs@ecs:/opt/fawrs/server/

# 3.2 配置：cp deploy/.env.example /opt/fawrs/.env 后逐项填（键名为 Spring Boot 宽松绑定，
#   直接覆盖 application.yml：数据库/Redis/品牌/fawrs.integration.* 六域/授权许可）

# 3.3 systemd
cp deploy/fawrs-server.service /etc/systemd/system/
systemctl daemon-reload && systemctl enable --now fawrs-server
systemctl status fawrs-server   # 看到 Started 且 curl 127.0.0.1:8081 返回欢迎语
```

## 4. 前端

```bash
# 4.1 管理端（本机构建后上传）
cd admin && npm run build:prod    # .env.production 的 VITE_APP_BASE_API=/prod-api
scp -r dist/* fawrs@ecs:/opt/fawrs/admin/dist/

# 4.2 门店端 H5（可选；小程序为主）
cd app && npm run build:h5
scp -r dist/build/h5/* fawrs@ecs:/opt/fawrs/app-h5/

# 4.3 Nginx
cp deploy/nginx.conf /etc/nginx/conf.d/fawrs.conf   # 改域名/证书路径
nginx -t && systemctl reload nginx
```

## 5. 上线 checklist

- [ ] `curl https://域名/prod-api/` 返回欢迎语；admin 登录页可开
- [ ] 平台 000000 admin 登录 → 配置中心确认六域 provider 与 Mock 状态
- [ ] `/opt/fawrs/.env` 设置 `FAWRS_INTEGRATION_WECHAT_MOCK_ALLOWED=false`（`prod` 默认即 false）；禁止生产使用模拟加微、模拟出款、模拟代发和未验签 Mock 支付回调
- [ ] 微信支付回调 `https://域名/fawrs/pay/notify` 公网可达（微信商户平台配置同地址）
- [ ] 微信第三方平台事件 `https://域名/fawrs/wechatopen/notify` 已填到微信开放平台后台
- [ ] crontab 配置 `deploy/backup.sh`（每日备份，保留 14 天）
- [ ] 第一个批发商开户 → 门店端 H5 登录报一单 → 后台可见 → 计费扣件 → ERP 同步日志成功

### 5.1 企微活码领奖链路（M11-11.8，按企业逐个配置）

- [ ] `FAWRS_INTEGRATION_QRCODE_CLAIM_BASE_URL=https://域名/fawrs/qrcode/r`；打印二维码与欢迎语领取链接使用该基址，旧 `/wework/oauth` 仅为兼容提示入口，不再承担加微绑定
- [ ] `FAWRS_INTEGRATION_QRCODE_SECRET_KEY` 使用稳定随机值；新部署至少 32 字节，已有环境沿用原密钥（兼容旧变量 `FAWRS_INTEGRATION_QRCODE_SECRETKEY`），不可随意更换
- [ ] `FAWRS_INTEGRATION_QRCODE_WEWORK_API_BASE=https://qyapi.weixin.qq.com`、`FAWRS_INTEGRATION_QRCODE_PAY_API_BASE=https://api.mch.weixin.qq.com`；仅本地/测试桩覆盖
- [ ] `FAWRS_INTEGRATION_QRCODE_MIN_REDPACK_FEN=100`（默认最低 1 元；如调整须先确认微信红包规则与运营活动）
- [ ] `FAWRS_QRCODE_PAYMENT_QUERY_ENABLED=true`，保证 `PROCESSING/UNKNOWN` 发放单按退避策略查询原商户单
- [ ] 企微管理后台 → 客户联系回调配置：URL 填 `https://域名/fawrs/qrcode/wework/callback?tenantId=<企业租户号>`，Token/EncodingAESKey 自行生成 → 点保存前先把同值配入租户后台「企微凭证」页（否则 URL 验证不过）
- [ ] 「企微凭证」页配齐消息五要素（corpid/自建应用 secret/agentid/回调Token/回调AESKey）和接待成员 → 点「检测已保存的 corpid/secret」验证基础连接；通道核查 `GET /fawrs/platform/integration/check?tenantId=X` 只有客户联系与出款要素均齐全才返回 OK，否则返回 501 和缺项
- [ ] 企微可信域名：自建应用「网页授权及 JS-SDK 可信域名」+ 客户联系「可信域名」均登记 claim-base-url 的域（按企微指引下放校验文件到静态目录）
- [ ] 服务器出口 IP 登记企微「企业可信 IP」（回调与 API 调用）
- [ ] 领奖实测：已上报码打开 `/fawrs/qrcode/r` 能看到 SKU 溯源和首次查询提示；未上报码允许先加微，但提示“等待门店登记销售”，不能提前出款；处理中订单不显示重复领取按钮；伪造签名进入统一异常页
- [ ] 同一顾客购买多件商品：完成企微 OAuth/欢迎语票据后，多枚已上报溯源码可分别领取；同一枚码重复领取和跨顾客领取均被拦截
- [ ] 只有显式 Mock 活动可验证模拟成功/失败/未知；切 `wework` 但材料不全时必须报配置错误，不得显示 Mock 成功
- [ ] 生产 `FAWRS_INTEGRATION_WECHAT_MOCK_ALLOWED=false`：Mock 加微、模拟出款、模拟代发、Mock 支付下单/查单/回调均应明确失败；不得出现“模拟成功”
- [ ] 红包切真（商户号材料和书面付款许可到位后）：「企微凭证」页补支付应用、商户号、APIv2 密钥和 PKCS12 证书 → 最小金额实发并查询原 `mch_billno` → 核对账单、预算占用和码状态
- [ ] 新版商家转账（可选）：先执行 V34，再在「企微凭证」页选择「新版微信商家转账」，配置 AppID、场景 ID、APIv3 密钥、商户私钥、证书序列号、微信支付公钥 ID/公钥与单笔上限；回调 `https://域名/fawrs/qrcode/wx-transfer/callback/{租户编号}` 必须公网可达并在微信商户平台登记
- [ ] 新版转账真实小额验收：逐笔确认模式验证 1 元确认/回调/原单查单；免确认模式验证首次授权和第二笔自动转账。没有真实商户凭证时只能完成 Mock/HTTP 桩测试，不得宣称已完成真实资金联调

## 5.1 数据库每日备份（M14.4）

- 脚本：`deploy/backup.sh`（单事务 mysqldump + gzip，保留 30 天自动清理；MySQL 5.7 兼容，8 客户端需 `FAWRS_DUMP_EXTRA_OPTS=--column-statistics=0`）
- 部署：`scp deploy/backup.sh root@<server>:/opt/fawrs/backup.sh && chmod +x /opt/fawrs/backup.sh`
- 定时（crontab -e）：`30 3 * * * FAWRS_DB_PASS=<rds密码> /opt/fawrs/backup.sh >> /opt/fawrs/backup/backup.log 2>&1`
- 环境变量：`FAWRS_BACKUP_DIR`（默认 /opt/fawrs/backup）、`FAWRS_DB_NAME/HOST/PORT/USER/PASS`、`FAWRS_BACKUP_KEEP_DAYS`（默认 30）
- 本地验证留证（2026-10-13）：fawrs 库 62 表全量导出 26K gz 成功
- 建议：每周把最新备份 rsync 到异地/OSS 一份（RDS 自身快照之外的双保险）

## 6. 日志与告警

- 应用日志：`journalctl -u fawrs-server -f`（systemd 捕获 stdout）；滚动落盘在 `/opt/fawrs/server/logs/`
- 慢/错告警（轻量）：crontab 每 5 分钟执行 `deploy/log-alert.sh`（grep ERROR 增量 → webhook 通知，占位实现按需接钉钉/企微机器人）
- 备份验证：每月挑一天 `gunzip < 最新备份 | mysql 恢复到 fawrs_restore` 演练

## 7. 升级

1. 备份（backup.sh 手动跑一次）
2. 按版本顺序执行增量 SQL（server/script/sql/fawrs/V*.sql，幂等性自行核对）
   - 若 V26 尚未执行，先执行 `V26__fawrs_product_excel_import.sql`；随后按顺序核对并执行 `V27__fawrs_trace_sku_print.sql`、`V28__fawrs_qrcode_record_index.sql`、`V29__fawrs_wework_redpack_order.sql`、`V30__fawrs_label_designer.sql`、`V31__fawrs_item_code_production.sql`、`V32__qrcode_prize_pool.sql`、`V33__qrcode_customer_return_identity.sql`、`V34__qrcode_wx_transfer.sql`、`V35__claim_owner_wecom.sql`、`V36__code_cycle_after_sales.sql`。可先运行对应预检 SQL 核对已有对象及商品重复键。
   - V27 新增全局发号序列、批次 SKU 明细和打印模板；V28 补记录索引；V29 新增加微意图、红包发放单及企微支付字段，并给码和绑定表加发放锁/openid 等列。执行后重新登录。
   - V27–V36 含 `ALTER TABLE`，低峰执行并评估锁表时间；每条迁移成功后记录版本，不要重复执行已成功的 `ADD COLUMN/ADD KEY`。V32 新增奖项表、支付单/领取记录奖项快照，并把旧 fixed/random 活动迁移为单保底奖项；若生产尚未执行 V32，必须先核对并完成 V32，不能直接跳级执行 V33。V33 新增顾客表、身份/上报/退货字段和 `901303` 权限，执行前先运行 `deploy/qrcode-v33-preflight.sql`；若 `901303` 已被其他菜单占用，必须停止并人工更换菜单 ID，禁止覆盖。V34 新增转账授权/回调事件表和支付单、租户配置字段，执行前运行 `deploy/qrcode-v34-preflight.sql`，已存在的列或索引必须跳过对应 ALTER。V35 新增领奖归属、员工企微资料、UnionID 密文和改派审计表，执行前运行 `deploy/qrcode-v35-preflight.sql`；`901304` 同名冲突或对象已存在时必须人工核对并跳过已完成语句。V36 新增销售周期、逐码退货和操作审计表，执行前运行 `deploy/qrcode-v36-preflight.sql`；只建立历史基线，不重置码状态，也不批量重新激活历史异常码。中途失败先停止发布并按具体错误处理。
3. **V32、V33、V34、V35、V36 必须先执行数据库迁移，再替换新 jar**，随后 `systemctl restart fawrs-server`；最后替换 Admin/H5/小程序并强制刷新。新 jar 会读写 `qrcode_prize/prize_id/prize_name`、V33 顾客/退货字段、V34 转账字段、V35 归属/企微字段和 V36 周期/退货码字段，不要跳过迁移。V32 详细验收与回退步骤见 `deploy/V32-PRIZE-POOL-UPGRADE.md`。
4. V35 上线后先保持活动开关“校验领奖员工”关闭，补齐员工 `wecomUserId`、员工专属二维码和门店“领奖默认”，抽查历史码归属；确认支付单创建前可补录/改派，已有支付单的码必须拒绝。开启校验后，未添加归属员工时落地页和领取页均不得出现领取按钮，应优先展示该员工的“联系我”二维码；动态二维码生成失败时使用员工静态二维码，并提示添加后重新扫码。真实企业微信 `externalcontact/get`、欢迎语和 UnionID 获取仍需企业真实账号验收。
5. 回滚：换回原 jar 和前端包；保留 V27–V36 新表/新列，旧版本代码可忽略。存在发放单、归属审计、周期、退货码和资金记录时不得直接删除 V29/V32/V33/V34/V35/V36 表；只有确认无相关数据并完成备份后才考虑回退数据库。

### 7.1 一键更新脚本（后续发布包）

后续发布包应在根目录附带 `deploy.sh`。打包前从仓库复制：

```bash
cp deploy/server-update.sh <发布包目录>/deploy.sh
chmod +x <发布包目录>/deploy.sh
```

服务器更新只需：

```bash
cd /tmp
tar -xzf fawrs-<版本>.tar.gz
cd fawrs-<版本>
# 先按本次发布说明执行必须的 SQL；没有迁移可跳过
bash deploy.sh
```

脚本会备份旧 jar、Admin 和 H5 到 `/opt/fawrs/backups/<时间戳>/`，替换发布包中包含的后端与前端，重启 `fawrs-server`，并轮询 `http://127.0.0.1:8081/` 健康检查。它不会修改 `/opt/fawrs/.env`，不会自动执行 SQL，也不会上传微信小程序。健康检查失败时会输出服务状态和最近日志；此时不要重复执行迁移或删除备份。

每次发布交付说明固定列出：发布包名与 SHA-256、是否需要 SQL 及顺序、一条部署命令、健康检查结果和人工验收项。

### 7.2 存量 RDS 升级命令示例

```bash
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < server/script/sql/fawrs/V26__fawrs_product_excel_import.sql
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < server/script/sql/fawrs/V27__fawrs_trace_sku_print.sql
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < server/script/sql/fawrs/V28__fawrs_qrcode_record_index.sql
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < server/script/sql/fawrs/V29__fawrs_wework_redpack_order.sql
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < server/script/sql/fawrs/V30__fawrs_label_designer.sql
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < server/script/sql/fawrs/V31__fawrs_item_code_production.sql
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < server/script/sql/fawrs/V32__qrcode_prize_pool.sql
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < deploy/qrcode-v33-preflight.sql
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < server/script/sql/fawrs/V33__qrcode_customer_return_identity.sql
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < deploy/qrcode-v34-preflight.sql
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < server/script/sql/fawrs/V34__qrcode_wx_transfer.sql
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < deploy/qrcode-v35-preflight.sql
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < server/script/sql/fawrs/V35__claim_owner_wecom.sql
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < deploy/qrcode-v36-preflight.sql
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < server/script/sql/fawrs/V36__code_cycle_after_sales.sql
```

预检只读，不会修改数据；确认 V33/V34/V35/V36 的表、列、索引和菜单不存在或已是本版本后再执行对应迁移。若目标库曾部分执行，应从迁移中移除已成功的语句后再执行剩余部分，切勿重复 `ADD COLUMN/ADD KEY`。预检列出已存在对象时不要再次执行对应 ALTER；V35 的数据画像和支付单统计只用于上线前核对，不会清理或重置正式码；V36 也不会批量重新激活历史异常码。

生产使用 RDS 自动备份/快照时可不再部署 `backup.sh`，但发布前必须确认备份可用并记录当前 jar、Admin/H5/小程序版本。不要用 OEM 空库种子覆盖生产库。

## 8. 性能基线

轻量压测脚本 `deploy/perf-test.py`（登录/扫码解析/查单/大屏聚合/报单写路径），基线结果见 `docs/PERF-REPORT.md`。
上线前建议在 staging（生产同规格、关闭 p6spy SQL 日志）复测并更新该报告。
