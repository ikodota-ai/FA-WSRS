# OEM 安装手册（代理商独立部署）

> 适用：代理商将 FA-WSRS 独立部署到自有服务器，成为本实例平台方（000000）。与软件方自营 SaaS 完全隔离（PRD §17）。
> 全程不用 Docker；CentOS/Ubuntu + MySQL 5.7 + JDK 17+ + Nginx。

## 0. 交付物清单

| 物 | 说明 |
|---|---|
| `ruoyi-admin.jar` | 后端可执行包 |
| `admin-dist/` | 管理端构建产物（已按贵司品牌构建，见《品牌更换手册》） |
| `fawrs-oem-seed.sql` | 空库初始化种子（框架 + 业务表 + 基础套餐/角色/字典，无演示数据） |
| `deploy/` | backup.sh / fawrs-server.service / nginx.conf / log-alert.sh / perf-test.py |
| `license.lic`（可选） | 授权许可文件（见《品牌更换手册》§授权机制） |

## 1. 准备

1. MySQL 5.7（字符集 utf8mb4）：`create database fawrs default character set utf8mb4 collate utf8mb4_general_ci;`
2. 导入种子：`mysql --default-character-set=utf8mb4 -uroot -p fawrs < fawrs-oem-seed.sql`
3. Redis 6+（本地或内网可达）
4. JDK 17+：`java -version` 确认

## 2. 配置

编辑 `/opt/fawrs/.env`（全量键位见 `deploy/.env.example`——键名为 Spring Boot 宽松绑定，直接覆盖 application.yml），最少需要：

```bash
# 数据库（注意键名：spring.datasource.dynamic.datasource.master.*）
SPRING_DATASOURCE_DYNAMIC_DATASOURCE_MASTER_URL=jdbc:mysql://localhost:3306/fawrs?useUnicode=true&characterEncoding=UTF-8&useSSL=true&serverTimezone=GMT%2B8&allowPublicKeyRetrieval=true&nullCatalogMeansCurrent=true
SPRING_DATASOURCE_DYNAMIC_DATASOURCE_MASTER_USERNAME=fawrs
SPRING_DATASOURCE_DYNAMIC_DATASOURCE_MASTER_PASSWORD=******

# 品牌（来自品牌包 server-brand.env；运行时品牌键 FAWRS_BRAND_*）
SPRING_APPLICATION_NAME=云销通快速报销售系统
FAWRS_BRAND_PLATFORM_NAME=云销通快速报销售系统
FAWRS_BRAND_SERVICE_PHONE=400-000-0000

# 授权（可选，启用许可机制时）
FAWRS_LICENSE_ENABLED=true
FAWRS_LICENSE_FILE=/opt/fawrs/license.lic
FAWRS_LICENSE_PUBLIC_KEY=<软件方提供的公钥Base64>
```

## 3. 部署后端

```bash
mkdir -p /opt/fawrs/server/logs /opt/fawrs/server/data/upload
cp ruoyi-admin.jar /opt/fawrs/server/
cp deploy/fawrs-server.service /etc/systemd/system/   # 按需改 WorkingDirectory/EnvironmentFile
systemctl daemon-reload && systemctl enable --now fawrs-server
journalctl -u fawrs-server -f                          # 看到 Started DromaraApplication 即成功
curl http://127.0.0.1:8080/                            # 返回「欢迎使用<品牌名>后台管理框架」
```

## 4. 部署管理端 + Nginx

```bash
mkdir -p /opt/fawrs/admin && cp -R admin-dist/* /opt/fawrs/admin/
cp deploy/nginx.conf /etc/nginx/conf.d/fawrs.conf      # 改 server_name 与证书路径
nginx -t && systemctl reload nginx
```

## 5. 首次登录与初始化

1. 打开 `https://<域名>/`，租户选 `000000`，账号 `admin` / `admin123`（**立即修改密码**）
2. 「租户管理」把 `000000` 公司名改为贵司名称；「系统管理-部门管理」根部门改名
3. 按《运营手册》开第一个批发商，跑通：开户 → 建档 → 门店端报一单 → 后台可见 → 计费扣件
4. crontab 配置 `deploy/backup.sh`（每日备份，保留 14 天）、`deploy/log-alert.sh`（5 分钟巡检）

## 6. 验证清单

- [ ] 根路径欢迎语为品牌名；登录页标题/版权/侧栏为品牌
- [ ] admin 可登录；菜单含 批发业务/平台运营/厂家中心（厂家套餐）
- [ ] 开户批发商 → 门店端 H5 登录报单 → 销售查询可见 → 计费流水扣件
- [ ] （启用授权时）`journalctl -u fawrs-server | grep LICENSE` 显示「许可有效」
