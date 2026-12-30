# V42 商城履约发货与 SKU 净销量部署说明

V42 将商城订单作为拣货依据：Excel 导入不产生销售、不扣费；仓库扫描溯源码确认发货后，才生成 `MALL` 销售单、计费并激活码。本版同时增加异常发货审计、商城退货仓库归属、商城事件接口和 SKU 颜色/尺码净销量分析。

## 1. 上线前确认

- 已执行 V40、V41；不要跳过 V41 直接升级。
- 已通过 RDS 备份或快照保留可恢复点。
- 当前后端目录为 `/opt/fawrs/server`，Admin 为 `/opt/fawrs/admin/dist`，H5 为 `/opt/fawrs/app-h5`。
- 本版不需要新增环境变量，不需要修改 Nginx。
- `V42__mall_order_fulfillment.sql` 不是幂等脚本，禁止重复执行。

## 2. 结构预检

在目标 RDS 的业务库执行：

```text
deploy/mall-v42-preflight.sql
```

四个结果集均应为 **0 行**：前三类表示 V42 结构尚不存在，最后一类表示 V40/V41 依赖完整。若已有 V42 表、字段或菜单，先停止并核对当前版本；若缺少依赖，先补齐对应历史版本。

## 3. 执行迁移

执行：

```text
server/script/sql/fawrs/V42__mall_order_fulfillment.sql
```

迁移后应包含：

- `mall_order`、`mall_order_item`、`mall_import_row`、`mall_order_change_log`
- `warehouse_shipment`、`warehouse_shipment_item`、`warehouse_shipment_code`、`warehouse_order_exception`
- `sale_order.mall_order_id/warehouse_id/warehouse_shipment_id`
- `sale_import_batch.skipped_rows/skipped_quantity`
- 菜单与权限 `9018`、`901801`、`901802`、`901803`、`901804`、`9019`
- 企业管理员/运营/仓管默认角色权限补齐

历史 V40 逐码商城单仍保留为 `MALL` 历史销售，不重算、不合并；V41 仓库直发仍为 `WAREHOUSE`。

## 4. 更新应用

解压发布包后，在包目录执行：

```bash
bash server-update.sh "$PWD"
```

脚本会备份旧 jar、Admin、H5，更新后重启并做健康检查；不会执行 SQL，也不会修改 `/opt/fawrs/.env`。

也可手动替换 `ruoyi-admin.jar`、`admin-dist` 和 `app-h5` 后重启 `fawrs-server`。小程序产物位于 `mp-weixin.tar.gz`，需重新上传并提交审核或设为体验版。

## 5. 上线配置

1. 企业管理员确认“商城履约”和“SKU 销量分析”菜单可见；运营角色按职责勾选导入、调整、取消/关闭和异常发货授权。
2. 仓管角色保留 `fawrs:warehouse:ship` 与 `fawrs:warehouse:shipOverride`；异常发货授权只发给可信任负责人。
3. 在子账号数据范围中给仓管勾选实际仓库。未授权仓库不能发货或退货。
4. 商城订单中的门店、店员是销售与领奖归属；实际操作仓管记录在销售单和出库单上。

## 6. 冒烟验收

1. 导入一张同时包含 FA 商品和未匹配商品的订单：只生成 FA 履约单，跳过行有原因；整单未匹配时不生成空单。
2. 重复导入相同外部订单号：不新增重复履约单。
3. 同一订单分两批扫码发货：第一批为部分发货，第二批达到数量后为已发完；两次销售单数量分别等于本批实际扫码数。
4. 导入前后钱包流水不变；确认发货后只按本批件数扣费一次，码变为已上报。
5. 重复码、伪造码、跨租户码、已上报或已领奖码不能出库。
6. 错 SKU、超量默认拦截；有异常授权的人员填写原因后可发货，出库码、订单行和异常原因可追溯。
7. 未发货订单取消不产生退费；部分发货后关闭余量不影响已生成销售。
8. 商城已发货商品退货时只能定位实际发货仓库，退货计费、佣金和码周期沿用现有售后流程。
9. 同一外部订单分多批发货不触发历史外部订单号唯一约束；每笔销售都有 `mallOrderId` 和出库单关联。
10. SKU 报表核对销量、退货量、净销量、颜色×尺码矩阵和导出；分别筛选 `STORE/WAREHOUSE/MALL`。
11. 大屏 `MALL_IMPORT` 只出现在事件流，不进入 KPI；`MALL_REPORT` 进入销售统计。V44 再调整视觉布局。

## 7. 回滚边界

应用异常时恢复旧 jar、Admin、H5 并重启。**保留 V42 新表、新字段、菜单和角色数据**，不要删表、删列或删除菜单。旧版本运行期间不要再处理新的商城履约发货。只有必须整体回退数据库时，才由 DBA 使用 RDS 备份或快照恢复。

## 8. OEM 空库

全新 OEM 空库导入重新生成的：

```text
server/script/sql/fawrs/fawrs-oem-seed.sql
```

种子应包含 V42 表、`9018/9019` 菜单和默认角色定义。不要把 OEM 种子导入已有生产库。
