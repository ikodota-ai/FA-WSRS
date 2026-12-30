# V41 企业仓库发货扫码与退货收货部署说明

V41 增加企业仓库组织、企业子账号手机登录、扫码暂存后统一发货、按原销售单退货，以及销售/售后渠道展示。

## 1. 上线前确认

- 已成功执行 V40；不要在未执行 V40 的库上直接执行 V41。
- 已通过 RDS 备份或快照保留可恢复点。
- 确认当前站点后端为 `/opt/fawrs/server/ruoyi-admin.jar`，管理端目录为 `/opt/fawrs/admin/dist`，H5 目录为 `/opt/fawrs/app-h5`。
- 本版本不需要新增环境变量，不需要修改 Nginx 路径。
- V41 迁移不是幂等脚本，重复执行可能因列或索引已存在而失败。

## 2. 执行结构预检

在目标 RDS 的 `fawrs` 库执行：

```text
deploy/warehouse-v41-preflight.sql
```

预期两个结果集均为 **0 行**。若已存在同名列、菜单或索引，先停止迁移并核对当前库版本，不要继续重复执行。

## 3. 执行数据库迁移

执行：

```text
server/script/sql/fawrs/V41__warehouse_ship_return.sql
```

迁移完成后应包含：

- `store.org_type/contact_name/contact_phone`
- `sale_order.business_channel/report_operator_type/report_operator_id/report_operator_name`
- `sale_return_order.operator_type/operator_id/operator_name`
- 菜单 `9017、901701、901702、901703、901704`
- 企业默认“仓管”角色及相关菜单权限

历史销售单默认归入 `STORE`；已有外部订单号的历史商城补报单回填为 `MALL`。

## 4. 部署后端和管理端

在解压后的发布包目录执行（脚本会备份旧 jar、Admin、H5，再更新并重启健康检查；不会执行 SQL，也不会修改 `.env`）：

```bash
bash server-update.sh "$PWD"
```

也可以手动备份后替换：

```bash
cp -f ruoyi-admin.jar /opt/fawrs/server/ruoyi-admin.jar
chmod 0644 /opt/fawrs/server/ruoyi-admin.jar
systemctl restart fawrs-server
sleep 10
systemctl status fawrs-server --no-pager
curl 127.0.0.1:8081
```

将管理端 `dist` 内容发布到 `/opt/fawrs/admin/dist`，将 H5 构建内容发布到 `/opt/fawrs/app-h5`。静态文件如有缓存，发布后强制刷新；微信小程序需重新上传、提交审核或设为体验版。

## 5. 上线配置

1. 使用企业管理员进入“仓储管理”，创建企业直发仓。
2. 在“子账号”中新建仓管账号，选择“仓管”角色或按需勾选仓储菜单。
3. 在该账号“数据范围”中勾选可操作的仓库。只勾角色不勾仓库，仍看不到仓库数据。
4. 仓管使用完整账号 `前缀@企业编号` 登录 H5 或小程序，例如 `warehouse@952446`。
5. 确认该账号仅能看到被授权仓库；发货权限与退货权限分别由 `fawrs:warehouse:ship`、`fawrs:warehouse:return` 控制。

## 6. 冒烟验收

1. 仓库 A 的账号看不到仓库 B；直接请求仓库 B 的接口返回无权限。
2. 连续扫描多枚未上报溯源码，可去重、移除；确认发货后生成一张仓库销售单。
3. 管理端销售单显示“仓库发货”、企业直营、仓库名称和操作人；不产生门店营业员和店员佣金。
4. 退货扫码只能定位本仓发出的原销售单；提交后售后中心显示渠道、退货操作人和完整周期记录。
5. 支付处理中或结果未知的码不能退货；已领奖历史、支付记录和风险记录仍保留。
6. 门店账号、商家账号、店员报销售和商城 Excel 补报回归正常。

## 7. 回滚边界

应用异常时恢复旧版 `ruoyi-admin.jar`、管理端和 H5 静态包并重启服务即可。**保留 V41 新增列、索引、菜单和角色数据**，不要执行删列、删表或删除菜单的破坏性回滚。

旧版本通常会忽略新增字段；但不要在旧版本运行期间继续执行仓库发货/退货，以免产生旧页面无法完整展示的数据。数据库恢复仅在必须整体回退到迁移前状态时，由 DBA 使用 RDS 备份或快照处理。

## 8. OEM 空库

全新 OEM 空库直接导入最新的：

```text
server/script/sql/fawrs/fawrs-oem-seed.sql
```

种子已包含 V41 结构、`9017` 系列菜单和仓管角色定义。不要把 OEM 种子导入已有生产库。
