# V37 售后风险中心部署顺序

1. 备份数据库，并确认当前后端版本包含 V36。
2. 在目标库执行 `qrcode-v37-preflight.sql`。六个风险表、四个菜单和相关唯一索引的查询结果应为空；若已有对象，先核对是否为人工创建，不要直接重复执行迁移。
3. 执行 `server/script/sql/fawrs/V37__after_sales_risk_center.sql`。该迁移不是幂等脚本。
4. 部署包含 `/fawrs/risk/**` 的后端 jar，并重启 `fawrs-server`。
5. 部署 Admin 生产包。门店 H5/小程序本阶段无页面改动，无需重新发布。
6. 企业管理员重新登录并强制刷新，进入“风险中心”，核对阈值、动作、通知通道和负责人。
7. 用测试企业验证：成功领奖后退货才计险；达到阈值产生预警；码冻结/店员新周期拦截生效；管理员解除后 `open_key` 已清空并可再次形成新预警；手机链接只能使用一次。

迁移只自动授予各企业 `admin` 角色。自定义子账号角色如需查看、处理或配置风险中心，须在“角色管理”中单独勾选 `fawrs:risk:list/handle/config/recipient`；风险规则和负责人还要求该账号具有全部商家数据权限。

全新 OEM 空库直接导入最新的 `server/script/sql/fawrs/fawrs-oem-seed.sql` 即可，该种子已包含 V37 的六张表、菜单和套餐权限，无需再次执行 V37 迁移。

公开手机页路径为 `/fawrs/risk/handle/{token}`，经过现有 `/prod-api/` 反向代理访问，无需新增 Nginx 站点。若站点使用“浏览器 HTML 请求回退 Admin SPA”的规则，必须让 `^/fawrs/risk/` 优先直转后端；可将 `deploy/nginx-fawrs-routes.conf` 的两个 location 合并到宝塔站点，执行 `nginx -t && nginx -s reload`。确保公网 HTTPS 可访问；不要把随机 token 原文写入日志或公开截图。

本阶段尚未建立佣金台账，因此 `FREEZE_STAFF_COMMISSION` 只保存风险动作并供后续阶段读取，不会冻结一笔尚不存在的佣金；当前实际出款拦截为 `FREEZE_CODE_CLAIM` 和 `BLOCK_NEW_CLAIMS`。

真实企微、公众号和短信通道仍需使用测试企业手工验收。通知失败只记录 `qrcode_risk_delivery`，不回滚退货；支付处理中的订单不由风险任务中断。
