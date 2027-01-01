# V46 企业统一开户与服务续费部署说明

本版本将“功能权限套餐、计费方式、服务期限、按件充值”拆开，并把企业管理调整为唯一开户入口。支持 `ITEM` 按件、`PERIOD` 包年/包月、`NONE` 不计费三种模式，以及试用、线下续期、微信 Native 续费和到期 7 天宽限期。

数据库前置条件：目标库至少已执行 V44。若尚未执行 V45，本包已附带 V45 SQL 与检查脚本，必须先补齐 V45，再执行 V46；若目标环境仍停留在 V43 或更早版本，应先按对应版本部署文档顺序升级，不能跳级只执行 V45/V46。

## 1. 影响范围

- 现有普通企业迁移为 `ITEM`，销售扣件、退货返件和充值逻辑保持原行为。
- 平台租户 `000000` 迁移为 `NONE`。
- 现有企业的 `trial_used=1`，不会重复获得自动试用。
- 当前已停用企业标记为 `MANUAL`；后续在线支付不会自动恢复，必须由平台明确勾选恢复。
- 不修改现有 `sys_tenant.expire_time`，不自动给存量企业增加或扣减服务时长。
- 本包包含后端 JAR 和 Admin；门店 H5 无需重新打包。

## 2. 部署前检查与补齐 V45

先使用 RDS 统一备份能力保留备份。若不确定 V45 是否执行过，先在目标 `fawrs` 库执行只读脚本：

```text
demo-v45-preflight.sql
```

检查 `platform_impersonation_log` 表以及菜单 `9111/9112`。只要二者缺失，就先执行：

```text
V45__demo_showcase_and_impersonation.sql
```

随后可执行 `demo-v45-postcheck.sql`。V45 只新增代操作审计表、权限和演示配置，不会自动重建或清空 `990424` 的业务数据；postcheck 中的演示业务行数在首次手动重置前可以为 0。每日自动重置脚本 `demo-v45-enable-reset.sql` 不属于本次必做步骤，不要顺手执行。

确认 V45 已完整后，再执行 V46 只读预检：

```text
deploy/subscription-v46-preflight.sql
```

重点确认：

- `current_database` 是目标 `fawrs`，不是测试库或其他 RDS 库。
- `tenant_billing_config`、`pay_order`、`sys_tenant` 均存在。
- `config_rows` 重复企业结果为空；若存在重复 `tenant_id`，先人工清理。
- `9113/9114` 菜单 ID、`900007/900008` 参数 ID 没有被其他无关记录占用。
- 记录当前停用企业，便于部署后核对 `disabled_reason=MANUAL`。

如遇菜单或参数 ID 冲突，不要直接执行迁移；先调整 V46 中对应 ID 并重新核对权限。

## 3. 执行数据库迁移

在 RDS `fawrs` 库执行：

```text
server/script/sql/fawrs/V46__tenant_service_subscription.sql
```

脚本可重复执行列迁移，新建服务价格表、续费记录表、支付单字段、平台参数和权限点。`pay_order.package_id` 会放宽为可空，以支持服务续费订单。

执行后运行：

```text
deploy/subscription-v46-postcheck.sql
```

正常情况下 `missing_config_count=0`，`000000` 为 `NONE`，其他存量企业为 `ITEM`，历史支付单均为 `ITEM_RECHARGE`。

## 4. 更新程序

将发布包 `fawrs-v46-subscription-20261231.tar.gz` 上传到服务器 `/tmp`，执行：

```bash
cd /tmp
tar -xzf fawrs-v46-subscription-20261231.tar.gz
cd fawrs-v46-subscription-20261231
bash server-update.sh "$PWD"
```

脚本自动备份旧 JAR 和 Admin 到 `/opt/fawrs/backups/<时间戳>`，替换程序、重启 `fawrs-server` 并检查 `http://127.0.0.1:8081/`。不会修改 `/opt/fawrs/.env`，也不会自动执行 SQL。

## 5. 上线验收

1. 平台超管强制刷新 Admin，确认“企业管理”是唯一新增企业入口，“功能权限套餐”“按件充值档位”“用量与充值”名称正确。
2. 在测试企业或 `990424` 验证 `PERIOD`：默认试用 15 天、续费记录、线下续期和到期时间顺延。
3. 验证 `ITEM`：销售报单仍扣件，退货仍返件，原充值下单和 Mock 回调可到账。
4. 验证 `NONE`：报销售不扣件、不产生余额不足拦截。
5. 将测试企业到期时间调到昨天，确认宽限期内后台只能访问订阅/身份/退出等接口，门店旧 Token 和新登录都立即提示到期；续费后恢复。
6. 在“服务价格”中配置包月、包年价格并上架。微信 Native 下单、查单和回调需用真实商户配置做小额验证；Mock 通过不代表真实支付已验证。
7. 验证人工停用企业：续费只延长服务期，不自动启用；平台勾选“同时恢复启用”后才恢复。
8. 如需要演示数据，再到“平台管理 → 平台配置中心”手动重置 `990424`；不要对 `000000`、`952446` 执行演示重置。

生产验收不要改动 `000000`、`952446` 的真实业务数据；需要修改期限时优先使用 `990424` 或专用测试企业，并在验收后恢复原期限。

## 6. 回滚

使用本次输出的备份目录恢复 `ruoyi-admin.jar` 和 `admin-dist`，然后重启：

```bash
systemctl restart fawrs-server
```

V46 新增字段和表可保留，不影响旧版本运行。不要删除 `tenant_renewal_record`、服务支付单或已有续费审计数据。若旧版本继续运行，存量企业仍按 `ITEM` 逻辑处理；但不要在旧版本中继续创建 `PERIOD/NONE` 企业，以免旧代码按件计费。

## 7. 尚未验证的外部能力

- 真实微信 Native 下单、支付回调、查单和金额核对。
- 生产商户证书、APIv3 密钥、支付回调域名和平台商户号配置。
- 微信支付成功但企业为人工停用时的生产人工恢复流程。

这些项目必须在上线前以小额真实支付验证，不能仅以自动化测试或 Mock 支付替代。
