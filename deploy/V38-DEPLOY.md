# V38 店员佣金部署顺序

1. 备份数据库，确认目标库已经执行到 V37。
2. 在目标库执行 `deploy/commission-v38-preflight.sql`。九张佣金表、五个菜单及相关权限查询结果应为空；若已有对象，先核对是否曾执行过开发期 V38，不要重复执行迁移。
3. 执行 `server/script/sql/fawrs/V38__staff_commission.sql`。该迁移不是幂等建表脚本。
4. 部署包含 `/fawrs/commission/**` 与 `/store-api/commission/**` 的后端 jar 并重启 `fawrs-server`。
5. 部署 Admin 生产包；店员 H5/小程序需要重新构建发布，微信小程序还需在微信开发者工具中上传并提交审核。
6. 企业管理员重新登录并强制刷新，进入“佣金中心”。V38 默认 `enabled=0`，确认比例、账期和付款渠道后再启用。
7. 自定义子账号角色需要单独勾选 `fawrs:commission:list/config/payout/export`；台账、配置和付款还要求该账号具有全部商家数据权限。迁移只自动授予各企业 `admin` 角色，不授予商家和门店账号。
8. 店员使用小程序登录后，从“我的 → 我的佣金”进入。微信收款身份必须通过 `uni.login` 绑定，且当前小程序 AppID 必须与转账 AppID 一致。

微信商家转账使用独立的 `staff_commission_config.wx_scene_id`，禁止复用顾客红包或顾客转账场景。启用前还需完成微信支付商户号、APIv3 密钥、商户私钥、证书序列号、微信支付公钥及公钥 ID 等配置，并确认商户号已开通新版“商家转账”能力。

店员转账回调地址为：

```text
https://fawrs.lanaoboxiang.com/fawrs/commission/wx-transfer/callback/{tenantId}
```

该地址已加入后端匿名回调白名单，并复用现有 Nginx `/fawrs/` 反向代理，无需新增站点。支付处理中或结果未知的付款单只允许主动查询，不允许重复发起或更换通道。

本迁移只对上线后的新销售周期计提，不追溯历史销售。付款前退货会取消佣金；付款后退货保留已付款记录并生成追回，可由后续可结算佣金自动抵扣，也可登记线下收回。

全新 OEM 空库直接导入最新的 `server/script/sql/fawrs/fawrs-oem-seed.sql` 即可，种子已包含 V38 的九张表、五个菜单和套餐权限，无需再次执行 V38。

## 开发期旧索引修正

如果某个环境曾执行早期 V38，`staff_payout_item` 可能存在 `uk_spi_commission(commission_id)` 唯一索引，导致同一佣金无法在首次付款失败后进入新付款单。先用 `information_schema.statistics` 核对。若确认只有旧索引且不存在重复付款明细，再执行：

```sql
alter table staff_payout_item
    drop index uk_spi_commission,
    add unique key uk_spi_payout_commission (payout_id, commission_id),
    add key idx_spi_commission (commission_id);
```

正式首次执行 V38 的环境已经是 `(payout_id, commission_id)` 联合唯一索引，不需要执行此修正。
