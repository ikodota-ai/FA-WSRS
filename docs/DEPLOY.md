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
# 推荐：OEM 种子一把导入（框架+全部 V1-V25 迁移+裁剪后干净基线，无演示账号/演示租户）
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
- [ ] 微信支付回调 `https://域名/fawrs/pay/notify` 公网可达（微信商户平台配置同地址）
- [ ] 微信第三方平台事件 `https://域名/fawrs/wechatopen/notify` 已填到微信开放平台后台
- [ ] crontab 配置 `deploy/backup.sh`（每日备份，保留 14 天）
- [ ] 第一个批发商开户 → 门店端 H5 登录报一单 → 后台可见 → 计费扣件 → ERP 同步日志成功

### 5.1 企微活码领奖链路（M11-11.8，按企业逐个配置）

- [ ] `fawrs.integration.qrcode.claim-base-url` 配生产值（`https://域名/fawrs/qrcode/r`，OAuth 回跳地址由其推导为 `https://域名/fawrs/qrcode/wework/oauth`）
- [ ] 企微管理后台 → 客户联系回调配置：URL 填 `https://域名/fawrs/qrcode/wework/callback?tenantId=<企业租户号>`，Token/EncodingAESKey 自行生成 → 点保存前先把同值配入租户后台「企微凭证」页（否则 URL 验证不过）
- [ ] 「企微凭证」页配齐消息五要素（corpid/自建应用 secret/agentid/回调Token/回调AESKey）→ 通道核查 `GET /fawrs/platform/integration/check?tenantId=X` 应显示「消息链路就绪」
- [ ] 企微可信域名：自建应用「网页授权及 JS-SDK 可信域名」+ 客户联系「可信域名」均登记 claim-base-url 的域（按企微指引下放校验文件到静态目录）
- [ ] 服务器出口 IP 登记企微「企业可信 IP」（回调与 API 调用）
- [ ] 领奖实测：企微 App 扫活动码 → 落地页「点击领取奖励」→ OAuth 授权 → 领奖页 → 领取成功（红包未切真前为 Mock 发放，claim_log channel=mock）
- [ ] 红包切真（商户号材料到位后）：「企微凭证」页补商户号+APIv3 → 实现确认 WeworkRedpackGateway → 小额实发一单验收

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
3. 替换 jar → `systemctl restart fawrs-server`；替换 dist → 无需重启
4. 回滚：换回原 jar + 库按备份恢复

## 8. 性能基线

轻量压测脚本 `deploy/perf-test.py`（登录/扫码解析/查单/大屏聚合/报单写路径），基线结果见 `docs/PERF-REPORT.md`。
上线前建议在 staging（生产同规格、关闭 p6spy SQL 日志）复测并更新该报告。
