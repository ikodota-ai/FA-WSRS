# 博翔零售快速报销售系统

博翔软件 · 鞋服行业快速报销售 SaaS（多租户）：门店扫码/OCR 报销售 → 批发商实时可见 → 按件计费扣减，支持退货/作废、营业员管理、智慧大屏、平台/厂家端、ERP 对接、公众号/短信提醒、微信在线支付、分商户独立小程序与 App。

- 后端：PHP 7.3 原生（无 Composer）+ MySQL（`backend/`：门店端 API + 批发商后台 `/admin` + 平台运营端 `/platform` + 厂家端 `/factory` + 支付回调 `/pay`）
- 门店端：uni-app（Vue3），一套代码出 **微信小程序 / H5 / App**；每个商户独立构建（`app/config.js`）

## 快速部署
见 [DEPLOY.md](DEPLOY.md)（统一域名 `https://dp.lanaoboxiang.com`）。

## 本地开发
1. 导入 `sql/schema.sql`、`sql/seed.sql`
2. `php backend/tools/reset_store_password.php HZ0001 123456`（门店）
3. `php backend/tools/reset_admin_password.php admin 123456`（批发商后台）
4. `php backend/tools/reset_platform_password.php root 123456`（平台总后台）
5. `php backend/tools/reset_factory_password.php factory 123456`（厂家端）
6. 改 `backend/config.php`（数据库、token_secret、OCR、通知、微信支付）
7. `php -S 127.0.0.1:8080 -t backend`

## 已实现
- 门店端：登录（限流）、扫码/OCR 报销售、退货/作废、营业员管理、分商户小程序/App
- 批发商后台：工作台、门店、商品、销售查询、智慧大屏、ERP 对接、在线充值
- 平台运营端：运营报表、商户开户、充值档位、账户流水、通知接收人
- 厂家端：全国看板、全国智慧大屏、代商户充值
- ERP 网关、按件计费、欠费额度、登录限流、公众号/短信提醒、微信在线支付（Native 扫码）

## 尚未实现（后续）
微信支付回调联调（需真实商户号/证书）、App 云打包出包（代码已预留）。
