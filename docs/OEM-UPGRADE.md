# OEM 升级手册

> 版本升级由代理商自行执行（或购买软件方运维服务）。升级包内容：新 `ruoyi-admin.jar`、新 `admin-dist/`、增量 SQL（`V*.sql`）、必要时新种子（全新部署用，升级不用）。

## 1. 升级前

```bash
deploy/backup.sh                                  # 手动备份一次（数据库 + 上传目录）
mysql --default-character-set=utf8mb4 -uroot -p fawrs -e \
  "select version() ; show tables like 'sale_order';"   # 记录现状
```

## 2. 执行增量 SQL

按版本顺序执行（**幂等性自行核对**，已执行过的跳过）：

```bash
for f in V11__*.sql V12__*.sql; do
  mysql --default-character-set=utf8mb4 -uroot -p fawrs < "$f"
done
```

> 升级包内附 `UPGRADE-NOTES.md`：本次包含哪些 V 文件、是否有数据迁移注意事项。

## 3. 替换程序

```bash
systemctl stop fawrs-server
cp ruoyi-admin.jar /opt/fawrs/server/ruoyi-admin.jar.new
mv /opt/fawrs/server/ruoyi-admin.jar /opt/fawrs/server/ruoyi-admin.jar.bak   # 留旧包回滚
mv /opt/fawrs/server/ruoyi-admin.jar.new /opt/fawrs/server/ruoyi-admin.jar
systemctl start fawrs-server
journalctl -u fawrs-server -f                       # 确认 Started

cp -R admin-dist /opt/fawrs/admin-dist.new
mv /opt/fawrs/admin /opt/fawrs/admin.bak && mv /opt/fawrs/admin-dist.new /opt/fawrs/admin   # dist 无需重启
```

## 4. 验证

- 登录后台 → 批发业务/平台运营核心页可开
- 门店端报一单测试单 → 后台可见 → 计费扣件 →（如对接 ERP）同步日志成功

## 5. 回滚

```bash
systemctl stop fawrs-server
mv /opt/fawrs/server/ruoyi-admin.jar.bak /opt/fawrs/server/ruoyi-admin.jar
mv /opt/fawrs/admin /opt/fawrs/admin.failed && mv /opt/fawrs/admin.bak /opt/fawrs/admin
# 数据库：增量 SQL 一般向下兼容可不回退；确需回退用 §1 备份恢复
systemctl start fawrs-server
```

## 6. 许可注意

- 升级不改变许可内容；到期日/机器指纹/批发商上限随 `license.lic` 不变
- 机器硬件/主板更换会导致机器指纹变化：换机前联系软件方重签许可（先执行 `deploy/machine-fingerprint.sh` 取新指纹）
