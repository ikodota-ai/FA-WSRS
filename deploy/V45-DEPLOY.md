# V45 演示企业 990424 与平台代操作部署说明

本版本新增可重复重建的 `990424` 演示数据、平台“进入企业”短期代操作、平台配置页“立即重置演示数据”，以及独立权限点和审计表。

## 1. 部署前检查

在 RDS 的 `fawrs` 库执行只读脚本：

```text
deploy/demo-v45-preflight.sql
```

重点确认：

- `990424` 企业存在且状态正常，并有 `admin` 角色管理员。
- 三项 `protected_count` 均为 `0`。若大于 `0`，先备份并人工核对真实资金流水，不要强制重置。
- 记录当前 `fawrs.demo.mode`；生产当前为 `off`，因此本说明不会自动开启每日重置。

首次重建前请按 RDS 统一备份策略保留一份备份。重置只应操作 `990424`，但生产执行前仍应确认连接的是目标 RDS。

## 2. 执行 V45 SQL

在 RDS `fawrs` 库执行：

```text
server/script/sql/fawrs/V45__demo_showcase_and_impersonation.sql
```

该脚本可重复执行，主要变更：

- 新建 `platform_impersonation_log`。
- 新增 `fawrs:platform:impersonate`、`fawrs:platform:demoReset` 两个权限点。
- 平台演示范围改为 `990424`，并修复平台 `demo` 账号的只读角色和企业范围。
- 仅当 `990424` 存在时恢复平台 `demo` 账号；不会重置已有 `demo` 密码。

脚本不会修改 `admin_demo` 密码，也不会修改企微、支付、证书、`qrcode_secret`、ERP、通知、授权或商城绑定配置。

## 3. 更新程序

将 `fawrs-v45-demo-impersonation-20261231.tar.gz` 上传到服务器 `/tmp`，执行：

```bash
cd /tmp
tar -xzf fawrs-v45-demo-impersonation-20261231.tar.gz
cd fawrs-v45-demo-impersonation-20261231
bash server-update.sh "$PWD"
```

脚本自动备份旧 JAR 和 Admin 到 `/opt/fawrs/backups/<时间戳>`，替换后端与 Admin，重启服务并执行健康检查。本包不包含 H5，脚本会跳过 H5；不会修改 `/opt/fawrs/.env`，也不会自动执行 SQL。

## 4. 首次重建与验收

1. 强制刷新 Admin，使用平台超管 `admin` 登录。
2. 进入“平台管理 → 平台配置中心”，点击“立即重置 990424 演示数据”，阅读确认后执行。首次重建约需 10–30 秒。
3. 再进入“企业管理/租户计费”，确认 `990424` 行显示“进入企业”。点击后应以 `admin_demo` 身份进入，顶部出现代操作横幅；点击“退出并返回平台”应恢复原平台登录态。
4. 退出后执行 `deploy/demo-v45-postcheck.sql`，核对商品 8、SKU 32、溯源码 180、销售单 125、领取记录 70、退货 10、佣金 113、商城单 13、发货单 12。
5. 按 `docs/DEMO-990424-ACCOUNTS.md` 分别验证企业员工、商家、店长和店员登录。
6. 平台 `demo` 账号登录后确认只能看到 `990424`，且所有写操作仍被拒绝。

演示账号、入口和登录字段见 `docs/DEMO-990424-ACCOUNTS.md`。除 `admin_demo` 和平台 `admin` 外，固定演示账号密码为 `123456`。

## 5. 可选：每日自动重置

只有在首次手动重置和验收通过后，才执行：

```text
deploy/demo-v45-enable-reset.sql
```

执行后每日 `04:00` 重建演示业务数据。保持 `fawrs.demo.mode='off'` 时，仍可在平台配置页手动重置；平台 `demo` 账号的只读限制不受该开关影响。

## 6. 回滚

代码回滚使用本次部署输出的备份目录恢复 `ruoyi-admin.jar` 和 `admin-dist`，然后重启 `fawrs-server`。

V45 的表和菜单可保留，不影响旧版本运行。如需恢复 V45 之前的平台演示租户配置，再执行：

```sql
UPDATE sys_config
SET config_value = '100001,100002', update_time = NOW()
WHERE tenant_id = '000000' AND config_key = 'fawrs.demo.tenants';
```

若生产原本没有 `100001/100002`，不要执行上面的恢复语句，可将配置改为空字符串。不要删除 `990424` 的业务数据作为回滚手段。
