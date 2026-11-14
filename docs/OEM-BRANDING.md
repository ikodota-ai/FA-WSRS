# OEM 品牌更换手册（含授权机制）

> 贴牌只需改本手册列出的配置位（PRD §17.2）。品牌包由软件方用 `deploy/brand-pack.sh` 一键构建并校验。

## 1. 品牌配置位总览

| 配置项 | 位置 | 生效方式 |
|---|---|---|
| 管理端标题/版权/侧栏标题 | `deploy/brand.env` → 构建期注入（`VITE_APP_TITLE/COPYRIGHT/LOGO_TITLE`） | brand-pack.sh 构建 dist |
| 管理端 favicon | brand.env `BRAND_FAVICON` | 构建后替换 dist/favicon.ico |
| 后端服务名（根路径欢迎语） | `server-brand.env` → `SPRING_APPLICATION_NAME` | 重启 fawrs-server |
| 门店端平台品牌/客服 | `server-brand.env` → `FAWRS_BRAND_PLATFORM_NAME/LOGO/SERVICE_PHONE` | 重启；门店端「我的」页/登录页展示 |
| 门店端应用名（App/小程序出包） | `app-manifest.snippet.json` → 合并 `app/src/manifest.json` name/description | 重新出包 |
| 运行时平台名/客服 | 后台「系统管理-参数设置」sys_config | 即时 |

## 2. 构建品牌包（软件方操作）

```bash
cp deploy/brand.example.env deploy/acme.env   # 按代理商改五项
deploy/brand-pack.sh deploy/acme.env          # 产出 deploy/out/brand-时间戳/
deploy/brand-check.sh deploy/out/brand-*/admin-dist deploy/acme.env   # 品牌断言必须全 OK
```

产物：`admin-dist/`（管理端）、`server-brand.env`（并入 `/opt/fawrs/.env`）、`app-manifest.snippet.json`、`MANIFEST.txt`。

## 3. 授权机制（可选，`fawrs.license.enabled`）

### 3.1 原理

- 许可文件 `license.lic`：`base64url(payloadJson).base64url(RSA-SHA256签名)`
- payload：签发方 / 机器指纹列表 / 到期日 / 批发商数上限（-1 不限）/ 备注
- 私钥软件方保管（`license-private.pem`，**绝不随交付物发出**）；公钥 Base64 配置到 `FAWRS_LICENSE_PUBLIC_KEY`
- 校验：启动时 + 每 5 分钟复检；**无效/过期/超限 → 系统只读**（写接口 403，读与登录不受影响）；`fawrs.license.on-invalid=exit` 可改为拒绝启动

### 3.2 签发流程（软件方）

```bash
# 一次性：生成密钥对
deploy/license-gen.sh keygen /path/to/keystore     # 公钥 Base64 配入服务端；私钥保密

# 每个代理商：先让其在目标机执行 deploy/machine-fingerprint.sh 取指纹（可多行，逗号拼接）
deploy/license-gen.sh sign /path/to/keystore/license-private.pem license-acme.lic \
  --issuer boxiang --expires 2027-12-31 --tenant-limit 50 \
  --machines "fp1,fp2" --note "ACME代理商2026"
# license-acme.lic 交付代理商放到 /opt/fawrs/license.lic
```

- `--machines ""` = 浮动许可（不绑机，可信代理商）
- 服务端日志出现 `[LICENSE] 许可有效: issuer=...` 即生效；`[LICENSE] 许可状态: ...` 为降级原因
- openssl 签发与服务端 Java 验签算法互通（SHA256withRSA + base64url 无填充）

### 3.3 换机/续期

- 换机：新机器执行 `machine-fingerprint.sh` 取指纹 → 软件方重签 → 替换 `license.lic` 重启
- 续期：同上（到期前 30 天办理）；临时可用 `--expires` 短期许可过渡

## 4. 边界（PRD §17.5）

- 各 OEM 实例数据完全隔离，互不知晓；软件方不做跨实例汇总（定制另议）
- 升级由代理商自行执行；不回传任何业务数据
