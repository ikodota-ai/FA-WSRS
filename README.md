# FA-WSRS 博翔零售快速报销售系统

仓库：git@github.com:ikodota-ai/FA-WSRS.git（私有，main 分支；构建产物与真实 .env 不入库）

鞋服行业多企业 SaaS：活码报销售 + 防伪溯源 + 企微领奖 + 计费充值 + OEM 贴牌。

## 技术栈

- 后端：Java 17+（本机 25）· Spring Boot 3 · RuoYi-Vue-Plus 5.6.2 · MySQL 5.7 · Redis
- 管理端：Vue3 + Element Plus（`admin/`）
- 门店端：uni-app（`app/`，H5 + 微信小程序同源）
- 演示 ERP：8090-8093 四端口桩服务

## 目录

| 目录 | 说明 |
|---|---|
| `server/` | Maven 多模块后端（ruoyi-admin 启动模块 / fawrs-business 业务域） |
| `admin/` | 管理后台前端 |
| `app/` | 门店端 uni-app（店员扫码报销售/店长管理/隐私政策） |
| `deploy/` | 部署脚本、备份脚本、OEM 种子生成、`out/` 生产产物（不入库） |
| `docs/` | PRD/PLAN/DEV-ENV/DEPLOY/PRIVACY 等全部文档 |
| `new-chat/` | 早期参考 demo（仅存档，不代表当前架构） |
| `对话内容.md.txt` | 原始需求对话记录 |

## 本地开发

```bash
# 后端（dev 配置连本地 MySQL fawrs 库 + Redis db0；测试用 fawrs_test + db1）
cd server && mvn -P dev -pl ruoyi-admin -am package -DskipTests=true
java -jar ruoyi-admin/target/ruoyi-admin.jar --spring.profiles.active=dev --server.port=8081

# 管理端（Node 22 + pnpm）
cd admin && pnpm install && pnpm dev        # 8088

# 门店端
cd app && pnpm install && pnpm dev:h5       # H5
```

详细环境/账号/冒烟记录见 `docs/DEV-ENV.md`；生产部署见 `docs/DEPLOY.md` + `deploy/.env.example`。

## 测试

```bash
cd server && mvn -P dev test -DskipTests=false   # 全量回归（当前 188 例）
```

## 里程碑

M1-M14 完成（组织/销售/活码/ERP/计费/大屏/OEM/小程序代发/企微领奖/演示模式/到期与看板/隐私与备份），明细见 `docs/PLAN.md`。
