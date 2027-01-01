# V47 收费项目统一入口部署说明

本版本只调整平台菜单和 Admin 页面，不修改后端 JAR、价格表、支付单或续费记录。适用于已部署 V46 的环境。

## 1. 执行前检查

在 RDS `fawrs` 库执行 `pricing-v47-preflight.sql`：

- `9102` 应为“按件充值档位”，权限为 `fawrs:platform:package`。
- `9113` 应为“服务价格”，权限为 `fawrs:platform:servicePlan`。
- `menu_9115_conflict_count` 必须为 `0`。若为 `1`，说明 `9115` 被其他菜单占用，停止执行并改用其他菜单 ID。

## 2. 先更新 Admin

上传 `fawrs-v47-pricing-20261231.tar.gz` 到服务器 `/tmp` 并解压，然后执行：

```bash
cd /tmp/fawrs-v47-pricing-20261231
bash web-update.sh "$PWD"
```

脚本只备份并替换 `/opt/fawrs/admin/dist`，不会重启后端、修改 `.env` 或执行 SQL。更新后强制刷新浏览器并重新登录，以重新加载动态菜单。

此时 V47 菜单尚未执行，原有“按件充值档位”和“服务价格”仍可使用。

## 3. 执行迁移

执行 `V47__unified_billing_pricing_menu.sql`。脚本可重复执行：

- 新增可见菜单 `9115 / 收费项目`。
- 隐藏 `9102`、`9113`，但保留其 URL、权限和角色关联。
- 给原来拥有 `9102` 或 `9113` 的角色授予 `9115`，不会额外授予 `9102/9113`。

执行 `pricing-v47-postcheck.sql`，确认 `9115.visible=0`、`9102/9113.visible=1`，且 `missing_role_grant_count=0`。

SQL 完成后再次强制刷新浏览器并重新登录。

## 4. 验收

1. 平台运营下只显示一个“收费项目”，页内有“按件充值档位”和“包期服务价格”。
2. 两类价格的新增、编辑、上下架、删除和分页行为与 V46 一致。
3. 直接访问 `/platform/package` 和 `/platform/service-plan` 仍可打开对应页签。
4. 仅有服务价格权限的账号只看到包期页签，且不会获得按件接口权限。

## 5. 回滚

先恢复本脚本输出的旧 Admin 备份，再执行：

```sql
UPDATE sys_menu SET visible = '0', component = 'fawrs/platform/package' WHERE menu_id = 9102;
UPDATE sys_menu SET visible = '0', component = 'fawrs/platform/servicePlan' WHERE menu_id = 9113;
DELETE FROM sys_role_menu WHERE menu_id = 9115;
DELETE FROM sys_menu WHERE menu_id = 9115;
```

不要删除 `9102/9113`，它们承载历史角色权限。
