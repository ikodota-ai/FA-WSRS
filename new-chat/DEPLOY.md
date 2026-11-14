# 部署指南 · 博翔零售快速报销售系统

> 统一域名：`https://dp.lanaoboxiang.com`
> - 门店端 H5：`https://dp.lanaoboxiang.com/`
> - 批发商后台：`https://dp.lanaoboxiang.com/admin/`
> - 后端接口：`https://dp.lanaoboxiang.com/api/`
>
> 环境：PHP 7.3+（启用 pdo_mysql + curl 扩展）+ MySQL。

## 一、服务器目录规划

假设站点根目录为 `/www/wwwroot/saas/`：

| 本地 | 上传到服务器 |
|---|---|
| `backend/` | `/www/wwwroot/saas/backend/`（含 api/ 与 admin/） |
| `sql/` | `/www/wwwroot/saas/sql/` |
| H5 构建产物 | `/www/wwwroot/saas/h5/` |

## 二、后端部署

1. 上传 `backend/`、`sql/` 到 `/www/wwwroot/saas/`。
2. 导入数据：
   ```
   mysql -uroot -p < /www/wwwroot/saas/sql/schema.sql
   mysql -uroot -p < /www/wwwroot/saas/sql/seed.sql
   ```
3. 初始化密码（seed 里是占位值，必须执行）：
   ```
   cd /www/wwwroot/saas
   php backend/tools/reset_store_password.php HZ0001 123456     # 门店登录密码
   php backend/tools/reset_admin_password.php admin 123456      # 批发商后台密码
   ```
4. 修改 `backend/config.php`：数据库账号密码、`token_secret`；如用 OCR，填百度 OCR 的 `api_key`/`secret_key` 并把 `enabled` 置 `true`。

## 三、Nginx 统一域名配置（H5 + 后台 + 接口同一域名）

```nginx
server {
    listen 443 ssl;
    server_name dp.lanaoboxiang.com;

    ssl_certificate     /path/fullchain.pem;
    ssl_certificate_key /path/privkey.pem;

    root /www/wwwroot/saas/h5;
    index index.html;
    location / {
        try_files $uri $uri/ /index.html;
    }

    location ~ ^/admin/.*\.php$ {
        root /www/wwwroot/saas/backend;
        include fastcgi_params;
        fastcgi_param SCRIPT_FILENAME $document_root$fastcgi_script_name;
        fastcgi_pass 127.0.0.1:9000;
    }

    location ~ ^/api/.*\.php$ {
        root /www/wwwroot/saas/backend;
        include fastcgi_params;
        fastcgi_param SCRIPT_FILENAME $document_root$fastcgi_script_name;
        fastcgi_pass 127.0.0.1:9000;
    }

    location ~ ^/(config\.php|lib/|tools/) {
        deny all;
    }
}
```

## 四、H5 门店端

1. HBuilderX 打开 `app/` → 发行 → 网站-H5。
2. 上传 `app/unpackage/dist/build/h5/` 到 `/www/wwwroot/saas/h5/`。
3. `app/utils/request.js` 的 `BASE_URL` 改为 `https://dp.lanaoboxiang.com`，重新构建。
4. 访问 `https://dp.lanaoboxiang.com/` → 门店登录（HZ0001 / 123456）。

## 五、批发商后台

1. 访问 `https://dp.lanaoboxiang.com/admin/`。
2. 账号：`admin / 123456`。
3. 功能：工作台、门店管理、商品资料、销售查询。

## 六、OCR 拍吊牌（可选）

门店端「OCR 报销售」依赖百度 OCR：在 ai.baidu.com 开通「通用文字识别」，把 `api_key` / `secret_key` 填进 `backend/config.php` 的 `ocr` 段，并把 `enabled` 改为 `true`。未配置时 OCR 会提示「未配置百度 OCR」，扫码报销售不受影响。

## 七、微信小程序

1. 微信公众平台注册小程序，改 `app/manifest.json` 的 `mp-weixin.appid`。
2. `app/utils/request.js` 的 `BASE_URL` 改为 `https://dp.lanaoboxiang.com`。
3. 公众平台「服务器域名」添加 `https://dp.lanaoboxiang.com` 为 request 合法域名。
4. HBuilderX 发行 → 小程序-微信 → 微信开发者工具预览/上传。

## 八、上线前安全清单
- [ ] 修改 `backend/config.php` 的数据库密码与 `token_secret`
- [ ] 初始化后删除或限制 `backend/tools/` 访问（Nginx 已 deny）
- [ ] 小程序 AppID、request 合法域名、H5 `BASE_URL` 已改
- [ ] 门店登录 / 后台登录加失败次数限制（防暴力破解，二期补）

## 九、平台运营端（总后台）

- 访问：`https://dp.lanaoboxiang.com/platform/`
- 初始化平台账号（seed 里是占位值）：
  ```
  php backend/tools/reset_platform_password.php root 123456
  ```
- Nginx 额外加一段（与 /admin、/api 同级）：
  ```nginx
  location ~ ^/platform/.*\.php$ {
      root /www/wwwroot/saas/backend;
      include fastcgi_params;
      fastcgi_param SCRIPT_FILENAME $document_root$fastcgi_script_name;
      fastcgi_pass 127.0.0.1:9000;
  }
  ```
- 功能：运营报表、商户管理（开户/停用/计费参数）、充值档位（买多少送多少）、账户流水（手动充值加件数）。

## 十、厂家端

- 访问：`https://dp.lanaoboxiang.com/factory/`
- 初始化厂家账号（seed 里是占位值）：
  ```
  php backend/tools/reset_factory_password.php factory 123456
  ```
- Nginx 额外加一段（与 /admin、/platform、/api 同级）：
  ```nginx
  location ~ ^/factory/.*\.php$ {
      root /www/wwwroot/saas/backend;
      include fastcgi_params;
      fastcgi_param SCRIPT_FILENAME $document_root$fastcgi_script_name;
      fastcgi_pass 127.0.0.1:9000;
  }
  ```
- 功能：全国看板（分省/分批发商汇总）、全国智慧大屏（地图下钻）。

## 十一、公众号/短信提醒

- 在 `backend/config.php` 的 `notify` 段配置：
  - 公众号：`appid`、`secret`、余额不足/充值成功模板ID
  - 阿里云短信：`access_key_id`、`access_key_secret`、`sign_name`、两个模板Code
  - `enabled` 设为 `true`
- 在总后台「商户管理 → 通知接收人设置」填每个商户的公众号 `openid`（关注公众号后获得）与短信手机号。
- 触发场景：余额 ≤ 阈值（默认100件）→ 余额不足提醒；手动充值成功 → 充值成功提醒。记录在 `notify_log`。

## 十二、每个商户独立小程序

每个 SaaS 商户（批发商）一套独立小程序：
1. 复制 `app/` 目录为独立工程。
2. 改 `app/config.js`：`TENANT_ID`（对应总后台商户 id）、`BRAND_NAME`（品牌名）。
3. 改 `app/manifest.json` 的 `mp-weixin.appid` 为该商户自己的小程序 AppID。
4. 改 `app/utils/request.js` 的 `BASE_URL`。
5. HBuilderX 发行 → 小程序-微信 / 网站-H5，单独上传。
> 门店端登录会根据 `config.js` 的 `TENANT_ID` 自动识别商户，门店只需输门店编码+密码。

## 十三、微信在线支付（Native 扫码）

- 在 `backend/config.php` 的 `wechatpay` 段配置：`mchid`、`appid`、`apiv3_key`、`merchant_serial_no`、`merchant_private_key`（PEM 内容或文件路径）、`platform_public_key`、`notify_url`，并把 `enabled` 置 `true`。
- Nginx 需放行微信回调（与 /api 同级）：
  ```nginx
  location ~ ^/pay/.*\.php$ {
      root /www/wwwroot/saas/backend;
      include fastcgi_params;
      fastcgi_param SCRIPT_FILENAME $document_root$fastcgi_script_name;
      fastcgi_pass 127.0.0.1:9000;
  }
  ```
- 商户平台里把支付回调地址配成 `https://dp.lanaoboxiang.com/pay/wechat_notify.php`。
- 计费层级：**商户有厂家 → 厂家端「代商户充值」代付；无厂家 → 批发商后台「在线充值」自助支付**。
- 支付二维码使用临时在线二维码服务（api.qrserver.com）；生产可替换为本地二维码库。

## 十四、App 打包（预留）

- 门店端一套代码已支持 **小程序 / H5 / App**。
- 打包 App：HBuilderX「发行 → 原生App-云打包」（需 DCloud AppID 与证书）。
- 多品牌壳：每个商户复制 `app/` → 改 `app/config.js`（`TENANT_ID`/`BRAND_NAME`）+ `manifest.json`（DCloud appid、`app-plus.distribute` 的包名/图标）→ 单独打包。
