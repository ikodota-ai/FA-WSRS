# 商城履约上报与来源拆分 V42 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 商城订单只作为拣货依据，仓库扫码确认发货时才形成 `MALL` 销售、计费并激活溯源码，同时提供 SKU 净销量分析。

**Architecture:** 新增独立的 `mall_order`、`mall_order_item` 和导入行表，不复用 V40 的逐码商城销售模型。发货事务复用 `SaleService.submit`、`QrcodeReportService` 和现有计费/售后能力，新增仓库出库单保存履约与异常关系。

**Tech Stack:** Java 17、Spring Boot、MyBatis-Plus、MySQL 5.7、Sa-Token、Vue 3、Element Plus、uni-app、ECharts、JUnit 5、Mockito、Vitest。

- 运行 Maven 前先执行 `export JAVA_HOME=$(/usr/libexec/java_home -v 17)`；若本机该命令仍指向 JDK 25，改为显式设置实际 JDK 17 安装目录，不能用 JDK 25 的结果冒充 JDK 17 验证。

## Global Constraints

- 不执行 `git commit`、`git push`、生产 SQL、生产部署或 RDS 变更，除非用户另行明确要求。
- 工作区已有 V41 未提交改动；不得重置、回滚或覆盖，不得删除未跟踪的 `docs/贝来米支付接口文档-261209.pdf`。
- 所有新业务表必须包含 `tenant_id`，查询必须沿用 MyBatis 租户拦截器或显式租户条件。
- 商城订单导入不计销量、不计费；只有发货确认后才创建 `MALL` 销售单。
- FA 无匹配 SKU 的原始商城行记为跳过，不阻断同单其他行。
- 新商城发货不生成 FA 店员佣金，但保留商城归属店员供领奖接待使用。
- 不新增实付金额、优惠分摊、库存、采购、物流 API 或商城数据库直连。
- 不修改溯源码 URL、签名和顾客领奖状态机；只复用现有上报、退货和周期能力。
- 后端包前缀为 `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/`，测试包前缀为 `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/`。

---

## File Structure

| 责任 | 文件 |
|---|---|
| V42 表、字段、菜单和角色 | `server/script/sql/fawrs/V42__mall_order_fulfillment.sql` |
| 上线前结构检查 | `deploy/mall-v42-preflight.sql` |
| 商城订单、明细、导入行 | `mall/domain/MallOrder.java`、`MallOrderItem.java`、`MallImportRow.java` |
| 出库、异常实体 | `mall/domain/WarehouseShipment.java`、`WarehouseShipmentItem.java`、`WarehouseShipmentCode.java`、`WarehouseOrderException.java` |
| Mapper | `mall/mapper/MallOrderMapper.java`、`MallOrderItemMapper.java`、`MallImportRowMapper.java`、`WarehouseShipmentMapper.java`、`WarehouseShipmentItemMapper.java`、`WarehouseShipmentCodeMapper.java`、`WarehouseOrderExceptionMapper.java` |
| SKU 匹配 | `mall/service/MallSkuMatcher.java` |
| 纯导入计划 | `mall/service/MallOrderImportPlanner.java` |
| Excel 导入和重处理 | `mall/service/MallOrderImportService.java` |
| 订单查询、取消、关闭和变更 | `mall/service/MallOrderService.java` |
| 发货校验和事务 | `mall/service/MallShipmentPlanner.java`、`MallWarehouseShipService.java` |
| 管理端和手机端接口 | `mall/controller/MallOrderController.java`、`mall/controller/StoreMallOrderController.java` |
| 销售归属和仓库权限 | `sales/service/SaleSubmitOptions.java`、`SaleService.java`、`org/service/WarehouseAccessService.java`、`sales/service/WarehouseReturnService.java` |
| 佣金开关 | `qrcode/service/QrcodeCycleService.java` |
| 大屏事件 | `mall/service/MallScreenEventService.java`、`screen/ScreenController.java` |
| SKU 报表 | `report/SkuSalesReportService.java`、`report/ReportController.java` |
| 管理端 API 和页面 | `admin/src/api/fawrs/mallOrder.ts`、`admin/src/views/fawrs/mall/index.vue`、`admin/src/views/fawrs/report/sku.vue` |
| 手机端 API 和页面 | `app/src/api/mall.ts`、`app/src/pages/warehouse/mall-orders.vue`、`app/src/pages/warehouse/ship.vue`、`app/src/pages.json` |
| 部署说明和 OEM 种子 | `deploy/V42-DEPLOY.md`、`server/script/sql/fawrs/fawrs-oem-seed.sql` |

---

### Task 1: V42 数据结构、状态和权限

**Files:**
- Create: `server/script/sql/fawrs/V42__mall_order_fulfillment.sql`
- Create: `deploy/mall-v42-preflight.sql`
- Create: `mall/domain/MallOrder.java`、`MallOrderItem.java`、`MallImportRow.java`
- Create: `mall/domain/WarehouseShipment.java`、`WarehouseShipmentItem.java`、`WarehouseShipmentCode.java`、`WarehouseOrderException.java`
- Create: `mall/mapper/MallOrderMapper.java`、`MallOrderItemMapper.java`、`MallImportRowMapper.java`、`WarehouseShipmentMapper.java`、`WarehouseShipmentItemMapper.java`、`WarehouseShipmentCodeMapper.java`、`WarehouseOrderExceptionMapper.java`
- Modify: `sales/domain/SaleOrder.java`
- Test: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/mall/MallOrderStatusTest.java`
- Modify: `platform/TenantDefaultRoleService.java`

**Interfaces:**
- Produces: `MallOrder.STATUS_PENDING/PARTIAL/SHIPPED/CLOSED/CANCELLED`。
- Produces: `MallOrderItem.getOrderedQty()`、`getShippedQty()`。
- Produces: 菜单 `9018`、`901801`、`901802`、`901803`、`901804`、`9019`。

- [ ] **Step 1: 写预检 SQL**

`deploy/mall-v42-preflight.sql` 对以下对象逐项查询 `information_schema` 和 `sys_menu`，已存在时必须停止并人工核对：

```sql
select table_name, column_name
from information_schema.columns
where table_schema = database()
  and (
    (table_name = 'sale_order' and column_name in ('mall_order_id','warehouse_id','warehouse_shipment_id'))
    or (table_name = 'sale_import_batch' and column_name in ('skipped_rows','skipped_quantity'))
  );

select table_name
from information_schema.tables
where table_schema = database()
  and table_name in (
    'mall_order','mall_order_item','mall_import_row',
    'warehouse_shipment','warehouse_shipment_item',
    'warehouse_shipment_code','warehouse_order_exception'
  );

select menu_id, menu_name, perms
from sys_menu
where menu_id in (9018,901801,901802,901803,901804,9019);
```

预期：全新待升级库返回 0 行；若 V42 曾在开发库执行，先核对迁移是否一致，不要重复执行。

- [ ] **Step 2: 写 V42 迁移**

迁移使用 MySQL 5.7 支持的语法，核心 DDL 如下；菜单插入必须使用 `where not exists`，套餐和角色授权沿用 V41 的幂等写法。

```sql
create table mall_order (
  id bigint auto_increment primary key,
  tenant_id varchar(20) not null,
  external_mch_id varchar(32) not null,
  external_order_no varchar(80) not null,
  external_sale_time datetime null,
  merchant_id bigint null,
  store_id bigint null,
  salesperson_id bigint null,
  salesperson_name varchar(64) null,
  status varchar(20) not null default 'PENDING',
  source_batch_id bigint null,
  content_hash char(64) not null,
  version int not null default 0,
  close_reason varchar(500) null,
  cancel_reason varchar(500) null,
  create_by bigint null,
  create_time datetime null,
  update_by bigint null,
  update_time datetime null,
  closed_time datetime null,
  unique key uk_mall_order_external (tenant_id, external_mch_id, external_order_no),
  key idx_mall_order_status (tenant_id, status, update_time),
  key idx_mall_order_store (tenant_id, store_id)
) engine=innodb default charset=utf8mb4 comment='商城溯源商品履约单';

create table mall_order_item (
  id bigint auto_increment primary key,
  tenant_id varchar(20) not null,
  order_id bigint not null,
  source_row_no int null,
  sku_id bigint not null,
  barcode varchar(64) not null,
  product_code varchar(64) not null,
  product_name varchar(128) not null,
  color_name varchar(64) not null,
  size_name varchar(64) not null,
  unit_price decimal(12,2) not null default 0,
  ordered_qty int not null,
  shipped_qty int not null default 0,
  create_time datetime null,
  update_time datetime null,
  key idx_mall_item_order (order_id),
  key idx_mall_item_sku (tenant_id, sku_id)
) engine=innodb default charset=utf8mb4 comment='商城履约单SKU明细';

create table mall_import_row (
  id bigint auto_increment primary key,
  tenant_id varchar(20) not null,
  batch_id bigint not null,
  row_no int not null,
  external_order_no varchar(80) null,
  raw_product_code varchar(64) null,
  raw_color_name varchar(64) null,
  raw_size_name varchar(64) null,
  raw_barcode varchar(64) null,
  raw_qty int null,
  raw_content text null,
  result_status varchar(24) not null,
  sku_id bigint null,
  message varchar(1000) null,
  reprocessed_time datetime null,
  reprocessed_by bigint null,
  create_time datetime null,
  key idx_mall_import_batch (batch_id),
  key idx_mall_import_order (tenant_id, external_order_no),
  key idx_mall_import_status (batch_id, result_status)
) engine=innodb default charset=utf8mb4 comment='商城导入原始行与跳过记录';
```

继续创建四张出库与异常表：

```sql
create table warehouse_shipment (
  id bigint auto_increment primary key,
  tenant_id varchar(20) not null,
  shipment_no varchar(64) not null,
  warehouse_id bigint not null,
  mall_order_id bigint null,
  sale_order_id bigint null,
  ship_type varchar(20) not null,
  request_id varchar(64) not null,
  operator_type varchar(20) null,
  operator_id bigint null,
  operator_name varchar(64) null,
  status varchar(20) not null default 'CONFIRMED',
  remark varchar(500) null,
  create_time datetime null,
  confirm_time datetime null,
  unique key uk_shipment_request (tenant_id, request_id),
  key idx_shipment_order (mall_order_id),
  key idx_shipment_warehouse (tenant_id, warehouse_id, create_time)
) engine=innodb default charset=utf8mb4 comment='仓库出库单';

create table warehouse_shipment_item (
  id bigint auto_increment primary key,
  tenant_id varchar(20) not null,
  shipment_id bigint not null,
  mall_order_item_id bigint null,
  sku_id bigint not null,
  barcode varchar(64) not null,
  product_code varchar(64) not null,
  product_name varchar(128) not null,
  color_name varchar(64) not null,
  size_name varchar(64) not null,
  qty int not null,
  exception_qty int not null default 0,
  key idx_shipment_item (shipment_id)
) engine=innodb default charset=utf8mb4 comment='仓库出库SKU明细';

create table warehouse_shipment_code (
  id bigint auto_increment primary key,
  tenant_id varchar(20) not null,
  shipment_id bigint not null,
  shipment_item_id bigint not null,
  order_id bigint not null,
  order_item_id bigint not null,
  code_id bigint not null,
  cycle_id bigint not null,
  unique_value varchar(64) not null,
  exception_flag char(1) not null default '0',
  create_time datetime null,
  unique key uk_shipment_code_cycle (cycle_id),
  key idx_shipment_code_shipment (shipment_id),
  key idx_shipment_code_value (unique_value)
) engine=innodb default charset=utf8mb4 comment='出库单与溯源码关系';

create table warehouse_order_exception (
  id bigint auto_increment primary key,
  tenant_id varchar(20) not null,
  order_id bigint not null,
  shipment_id bigint not null,
  code_id bigint null,
  exception_type varchar(32) not null,
  expected_sku_id bigint null,
  actual_sku_id bigint null,
  reason varchar(500) not null,
  operator_id bigint null,
  operator_name varchar(64) null,
  create_time datetime null,
  key idx_order_exception (order_id, create_time)
) engine=innodb default charset=utf8mb4 comment='商城订单异常发货审计';
```

最后增加：

```sql
alter table sale_order
  add column mall_order_id bigint null comment='商城履约单id' after import_batch_id,
  add column warehouse_id bigint null comment='实际发货仓库id' after store_id,
  add column warehouse_shipment_id bigint null comment='仓库出库单id' after mall_order_id,
  add key idx_sale_mall_order (tenant_id, mall_order_id),
  add key idx_sale_warehouse (tenant_id, warehouse_id);

alter table sale_import_batch
  add column skipped_rows int not null default 0 after error_count,
  add column skipped_quantity int not null default 0 after skipped_rows;
```

菜单：`9018` 商城履约（`fawrs/mall/index`、`fawrs:mallOrder:list`），`901801` 导入、`901802` 调整、`901803` 取消/关闭、`901804` 异常发货；`9019` SKU 销量（`fawrs/report/sku`、`fawrs:report:sku`）。同步 `sys_tenant_package` 的 `900001`，给老企业 `admin`、`ops` 角色补菜单，给 `warehouse` 角色补 `9018` 查询和 `901804`。

- [ ] **Step 3: 写状态测试**

```java
package org.dromara.fawrs.mall;

import org.dromara.fawrs.mall.domain.MallOrder;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class MallOrderStatusTest {
    @Test
    void derivesPartiallyAndFullyShipped() {
        assertThat(MallOrder.deriveStatus(5, 2, false)).isEqualTo(MallOrder.STATUS_PARTIAL);
        assertThat(MallOrder.deriveStatus(5, 5, false)).isEqualTo(MallOrder.STATUS_SHIPPED);
        assertThat(MallOrder.deriveStatus(5, 6, false)).isEqualTo(MallOrder.STATUS_SHIPPED);
        assertThat(MallOrder.deriveStatus(5, 2, true)).isEqualTo(MallOrder.STATUS_CLOSED);
    }
}
```

预期第一次运行失败：`deriveStatus` 尚不存在。

- [ ] **Step 4: 实现实体、Mapper 和状态方法**

实体使用 `@TableName`、`@TableId(type = IdType.AUTO)` 和 Lombok `@Data`，字段采用驼峰映射。`SaleOrder` 同步增加 `mallOrderId`、`warehouseId`、`warehouseShipmentId`，`SaleImportBatch` 增加 `skippedRows`、`skippedQuantity`。`MallOrder.deriveStatus` 实现：

```java
public static String deriveStatus(int orderedQty, int shippedQty, boolean closed) {
    if (closed) {
        return STATUS_CLOSED;
    }
    if (shippedQty <= 0) {
        return STATUS_PENDING;
    }
    return shippedQty >= orderedQty ? STATUS_SHIPPED : STATUS_PARTIAL;
}
```

`CANCELLED` 只能由取消动作显式设置，不能由数量推导。Mapper 均继承 `BaseMapper<T>` 并加 `@Mapper` 或沿用项目现有 Mapper 扫描方式。

- [ ] **Step 5: 运行测试和 SQL 校验**

Run:

```bash
cd server && mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest=MallOrderStatusTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: `BUILD SUCCESS`。在 MySQL 5.7 测试库执行 V42 后，再次运行预检应只显示已存在对象；不要在生产 RDS 执行。

---

### Task 2: SKU 匹配与混合订单导入计划

**Files:**
- Create: `mall/service/MallSkuMatcher.java`
- Create: `mall/service/MallOrderImportPlanner.java`
- Test: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/mall/service/MallSkuMatcherTest.java`
- Test: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/mall/service/MallOrderImportPlannerTest.java`

**Interfaces:**
- Produces: `MallSkuMatcher.Match match(String tenantId, String barcode, String productCode, String color, String size)`。
- Produces: `MallOrderImportPlanner.plan(List<InputRow> rows)`。

- [ ] **Step 1: 写匹配测试**

```java
@ExtendWith(MockitoExtension.class)
class MallSkuMatcherTest {
    @Mock SkuBarcodeMapper barcodeMapper;
    @Mock ProductSkuMapper skuMapper;
    @Mock ProductMapper productMapper;
    @InjectMocks MallSkuMatcher matcher;

    @Test
    void returnsEmptyWhenNeitherBarcodeNorStyleMatches() {
        when(barcodeMapper.selectOne(any())).thenReturn(null);
        when(productMapper.selectOne(any())).thenReturn(null);
        MallSkuMatcher.Match result = matcher.match(
            "952446", "UNKNOWN", "NO-SUCH", "均色", "26");
        assertThat(result.found()).isFalse();
        assertThat(result.reason()).contains("FA 无此商品/SKU");
    }
}
```

- [ ] **Step 2: 写混合订单计划测试**

```java
class MallOrderImportPlannerTest {
    private final MallOrderImportPlanner planner = new MallOrderImportPlanner();

    @Test
    void keepsMatchedRowsAndSkipsMissingSku() {
        var result = planner.plan(List.of(
            new MallOrderImportPlanner.InputRow(2, "M1", 11L, "BT001", 2, null),
            new MallOrderImportPlanner.InputRow(3, "M1", null, "OTHER", 1, "FA 无此商品/SKU")
        ));
        MallOrderImportPlanner.OrderPlan order = result.orders().get("M1");
        assertThat(order.accepted()).hasSize(1);
        assertThat(order.accepted().get(0).qty()).isEqualTo(2);
        assertThat(result.skipped()).hasSize(1);
        assertThat(result.skipped().get(0).rowNo()).isEqualTo(3);
    }

    @Test
    void doesNotCreateOrderWhenEveryRowIsSkipped() {
        var result = planner.plan(List.of(
            new MallOrderImportPlanner.InputRow(2, "M2", null, "OTHER", 1, "FA 无此商品/SKU")
        ));
        assertThat(result.orders()).isEmpty();
        assertThat(result.skipped()).hasSize(1);
    }
}
```

- [ ] **Step 3: 运行测试确认失败**

```bash
cd server && mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest='MallSkuMatcherTest,MallOrderImportPlannerTest' \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: compile failure because classes do not exist。

- [ ] **Step 4: 实现匹配器和计划器**

`MallSkuMatcher` 先按 `sku_barcode.barcode` 和 `tenant_id` 查询主条码，再通过 SKU 查商品；未命中时按 `product.code + color_name + size_name` 查询。返回记录：

```java
public record Match(boolean found, Long skuId, Long productId, String barcode,
                    String productCode, String productName, String colorName,
                    String sizeName, java.math.BigDecimal retailPrice, String reason) {
    public static Match missed(String reason) {
        return new Match(false, null, null, null, null, null, null, null, null, reason);
    }
}
```

`MallOrderImportPlanner` 按外部订单号分组，`skuId != null` 的行进入 `accepted`，其余进入 `skipped`。它不访问数据库、不计算金额、不调用计费。

```java
public record InputRow(int rowNo, String externalOrderNo, Long skuId,
                        String barcode, int qty, String skipReason) {}
public record AcceptedRow(int rowNo, Long skuId, String barcode, int qty) {}
public record SkippedRow(int rowNo, String externalOrderNo, String reason) {}
public record OrderPlan(String externalOrderNo, List<AcceptedRow> accepted) {}
public record Result(Map<String, OrderPlan> orders, List<SkippedRow> skipped) {}
```

- [ ] **Step 5: 运行测试确认通过**

运行 Step 3 的同一命令，Expected: `BUILD SUCCESS`。

---

### Task 3: Excel 导入、幂等、订单查询和跳过行重处理

**Files:**
- Create: `mall/dto/MallOrderExcelRow.java`
- Create: `mall/service/MallOrderImportService.java`
- Create: `mall/service/MallOrderService.java`
- Create: `mall/controller/MallOrderController.java`
- Modify: `sales/domain/SaleImportBatch.java`
- Test: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/mall/service/MallOrderImportServiceTest.java`

**Interfaces:**
- Produces: `MallOrderImportService.importExcel(InputStream, String)`。
- Produces: `MallOrderImportService.reprocessSkipped(Long batchId)`。
- Produces: `MallOrderService.page(...)`、`detail(Long)`、`cancel(Long, String)`、`closeRemainder(Long, String)`。
- API: `GET /fawrs/mall-order/page`、`GET /fawrs/mall-order/{id}`、`POST /fawrs/mall-order/import`、`GET /fawrs/mall-order/import/template`、`GET /fawrs/mall-order/batch/page`、`GET /fawrs/mall-order/batch/{batchId}`、`POST /fawrs/mall-order/batch/{batchId}/reprocess-skipped`、`POST /fawrs/mall-order/{id}/cancel`、`POST /fawrs/mall-order/{id}/close-remainder`。

- [ ] **Step 1: 写重复导入和全跳过测试**

使用 Mockito 构造 `MallOrderImportService`，让 mapper 第一次返回 null、第二次返回已有订单，并验证第二次不插入 `mall_order_item`、不调用任何 `BillingService`。

```java
@Test
void duplicateOrderDoesNotInsertItemsOrCharge() {
    when(orderMapper.selectOne(any())).thenReturn(existingOrder());
    service.importRowsForTest(List.of(row("M1", 11L, 2)), "same-hash");
    verify(itemMapper, never()).insert(any());
    verifyNoInteractions(billingService);
}
```

若将持久化方法拆成包可见的 `importRowsForTest`，它只接收已经解析的行和哈希，不读取 Excel。测试同时验证全跳过订单不调用 `orderMapper.insert`。

- [ ] **Step 2: 实现 Excel 行模型和导入**

`MallOrderExcelRow` 使用 FastExcel 注解：

```java
@Data
public class MallOrderExcelRow {
    @ExcelProperty("外部订单号") private String externalOrderNo;
    @ExcelProperty("商品条码") private String barcode;
    @ExcelProperty("货号") private String productCode;
    @ExcelProperty("颜色") private String colorName;
    @ExcelProperty("尺码") private String sizeName;
    @ExcelProperty("数量") private Integer qty;
    @ExcelProperty("下单时间") private String orderTime;
    @ExcelProperty("门店编码") private String storeCode;
    @ExcelProperty("店员账号或分销员ID") private String salespersonKey;
    @ExcelProperty("备注") private String remark;
    @ExcelIgnore private Integer rowNo;
}
```

导入服务沿用 `MallSaleImportService` 的 FastExcel 监听器模式：逐行读取、记录真实行号、校验订单号和正整数数量、调用 `MallSkuMatcher`、保存全部 `mall_import_row`。同一订单所有已匹配行通过校验后，在一个事务中创建 `mall_order` 和 `mall_order_item`。

内容哈希只对已匹配行的订单号、SKU、数量、门店、店员和下单时间规范化后计算；未匹配行变化不改变销售内容哈希。重复订单返回 `duplicate=true`，不更新数量。

- [ ] **Step 3: 实现查询和状态动作**

`detail` 返回：

```java
Map.of(
    "order", order,
    "items", items,
    "skippedRows", skippedRows,
    "shipments", shipments,
    "exceptions", exceptions
);
```

`cancel` 只允许 `PENDING`，`closeRemainder` 允许 `PARTIAL`。两个动作只更新履约单状态和原因，不修改 `sale_order`，不调用计费退回。

`reprocessSkipped` 只处理 `result_status=SKIPPED_NO_SKU` 的行；重新匹配成功后，若订单仍存在且未取消，可新增 `mall_order_item` 或累加尚未发货的同 SKU 数量；若原订单未创建，则补建订单。它不创建销售单、不扣费。已处理行写 `reprocessed_time/by`，避免重复补录。

- [ ] **Step 4: 暴露接口和权限**

控制器类使用 `@RequestMapping("/fawrs/mall-order")`，类级 `@SaCheckPermission("fawrs:mallOrder:list")`；导入、调整、取消/关闭和重处理分别使用 `fawrs:mallOrder:import/adjust/cancel`。

`GET /batch/page` 复用 `SaleImportBatchMapper` 分页查询当前租户的商城导入批次；`GET /batch/{batchId}` 返回 `batch`、`rows` 和 `errors`，其中 `rows` 来自 `mall_import_row`。

导入模板写出上述 10 列，文件名 `mall-order-fulfillment-template.xlsx`。

- [ ] **Step 5: 运行测试**

```bash
cd server && mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest=MallOrderImportServiceTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: `BUILD SUCCESS`。

---

### Task 4: 扫码发货计划、销售上报和异常授权

**Files:**
- Create: `mall/service/MallShipmentPlanner.java`
- Create: `mall/service/MallWarehouseShipService.java`
- Create: `mall/dto/MallShipBody.java`
- Modify: `sales/service/SaleSubmitOptions.java`
- Modify: `sales/service/SaleService.java`
- Modify: `qrcode/service/QrcodeCycleService.java`
- Test: `mall/service/MallShipmentPlannerTest.java`
- Test: `sales/SaleServiceMallAttributionTest.java`

**Interfaces:**
- Produces: `MallShipmentPlanner.plan(List<OrderItem> orderItems, List<ScanSku> scans, boolean override, String reason)`。
- Produces: `MallWarehouseShipService.ship(StoreLoginUser, MallShipBody)`。
- Produces: `SaleSubmitOptions.mallShipment(...)` 静态工厂。
- API: `GET /store-api/mall/order/page`、`GET /store-api/mall/order/{orderId}`、`POST /store-api/mall/order/{orderId}/ship`。

- [ ] **Step 1: 写发货计划测试**

```java
class MallShipmentPlannerTest {
    private final MallShipmentPlanner planner = new MallShipmentPlanner();

    @Test
    void rejectsUnknownSkuWithoutOverride() {
        var orderItems = List.of(new OrderItem(1L, 11L, 5, 0));
        assertThatThrownBy(() -> planner.plan(orderItems,
            List.of(new ScanSku(22L, 1)), false, null))
            .hasMessageContaining("订单中不存在的 SKU");
    }

    @Test
    void rejectsOverShipmentAndAllowsAuditedOverride() {
        var orderItems = List.of(new OrderItem(1L, 11L, 1, 0));
        assertThatThrownBy(() -> planner.plan(orderItems,
            List.of(new ScanSku(11L, 2)), false, null))
            .hasMessageContaining("超过订购数量");
        var plan = planner.plan(orderItems,
            List.of(new ScanSku(11L, 2)), true, "客户要求补发");
        assertThat(plan.exceptions()).hasSize(1);
        assertThat(plan.exceptions().get(0).exceptionType()).isEqualTo("OVER_QTY");
    }
}
```

- [ ] **Step 2: 实现纯计划器**

计划器返回每个订单行本次可累加数量和异常列表：

```java
public record OrderItem(Long itemId, Long skuId, int orderedQty, int shippedQty) {}
public record ScanSku(Long skuId, int qty) {}
public record ExceptionPlan(Long orderItemId, String exceptionType,
                            Long expectedSkuId, Long actualSkuId, int qty) {}
public record Plan(Map<Long, Integer> addShippedQtyByItem,
                   List<ExceptionPlan> exceptions) {}
```

同一 SKU 多笔扫描先合并。未知 SKU 生成 `SKU_NOT_IN_ORDER`；累计数量大于 `orderedQty - shippedQty` 生成 `OVER_QTY`。存在异常且 `override=false` 时抛出 `ServiceException`；`override=true` 但原因为空时同样拒绝。

- [ ] **Step 3: 扩展销售提交选项**

`SaleSubmitOptions` 在现有字段后追加：

```java
Long warehouseId,
Long attributionStoreId,
Long attributionSalespersonId,
Long mallOrderId
```

保留现有构造器签名，新增完整构造器和：

```java
public static SaleSubmitOptions mallShipment(Long mallOrderId, Long warehouseId,
                                             Long attributionStoreId,
                                             Long attributionSalespersonId) {
    return new SaleSubmitOptions(null, null, null, null, null, null,
        true, CHANNEL_MALL, warehouseId, attributionStoreId,
        attributionSalespersonId, mallOrderId);
}
```

`SaleService.submit` 在 `reportContextResolver.resolve(...)` 后，仅当 `options.attributionStoreId() != null` 时加载该门店和归属店员，并将 `reportContext` 替换为：

```java
reportContext = new SaleReportContext(attributionStore, attributionOwner, "MALL_ORDER");
```

实际仓库 ID 始终写入 `order.setWarehouseId(options.warehouseId())`；订单 `storeId/merchantId` 使用归属门店，无归属门店时继续使用仓库。`order.setMallOrderId(options.mallOrderId())`。

- [ ] **Step 4: 跳过商城 FA 佣金**

在 `QrcodeCycleService.createForReport` 中把：

```java
commissionService.onReported(code, order, item, cycle, now);
```

改为：

```java
if (!SaleSubmitOptions.CHANNEL_MALL.equals(order.getBusinessChannel())) {
    commissionService.onReported(code, order, item, cycle, now);
}
```

在 `QrcodeCycleServiceTest` 增加商城单验证 `verifyNoInteractions(commissionService)`，仓库直发仍验证 `onReported` 被调用。

- [ ] **Step 5: 实现事务发货**

`MallShipBody` 字段：

```java
@NotBlank private String requestId;
@NotNull private Long warehouseId;
@NotEmpty private List<String> contents;
private Boolean override;
private String overrideReason;
```

`StoreMallOrderController` 使用 `@RequestMapping("/store-api/mall/order")`，三个接口都接收当前 `StoreLoginUser`。列表支持 `warehouseId`、`status`、`keyword` 和 `PageQuery`；仓管只能查看本人有仓库权限的待发货订单，详情同时返回订单行、已扫/已发数量和归属店员。

`MallWarehouseShipService.ship` 顺序：

1. `warehouseAccess.requireWarehouse`。
2. 按 `tenant_id + request_id` 查 `warehouse_shipment`，存在则直接返回原出库详情。
3. 读取商城履约单和明细，校验状态不是 `CANCELLED/CLOSED`。
4. 使用 `WarehouseCodeInputParser` 解析全部码，检查本批重复；逐码读取商品和 SKU，形成 `ScanSku`。
5. 调用 `MallShipmentPlanner`；未授权异常不得进入写库。
6. 按实际 SKU 构造 `SaleSubmitBody.ItemInput`，每件数量等于该 SKU 的码数，`traceCodes` 保存完整码值。
7. 调用 `saleService.submit(user, submit, SaleSubmitOptions.mallShipment(...))`，`requestId` 与出库请求一致。
8. 创建 `warehouse_shipment`、明细和异常记录；通过 `sale_order_qrcode` 与 `qrcode_code_cycle` 回填每枚码的 `shipment_id` 对应关系。
9. 按计划累加 `mall_order_item.shipped_qty`，重算并更新 `mall_order.status`。
10. 回写 `sale_order.warehouse_shipment_id`。

所有步骤与 `SaleService.submit` 处于同一 Spring 事务。任何码失败、计费失败或并发状态更新失败都整体回滚。

- [ ] **Step 6: 运行后端测试**

```bash
cd server && mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest='MallShipmentPlannerTest,SaleServiceMallAttributionTest,QrcodeCycleServiceTest' \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: `BUILD SUCCESS`。

---

### Task 5: 仓库退货兼容与商城大屏事件接口

**Files:**
- Modify: `org/service/WarehouseAccessService.java`
- Modify: `sales/service/WarehouseReturnService.java`
- Create: `mall/service/MallScreenEventService.java`
- Modify: `screen/ScreenController.java`
- Test: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/org/service/WarehouseAccessServiceMallTest.java`
- Test: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/sales/WarehouseReturnServiceMallTest.java`

**Interfaces:**
- Produces: `GET /fawrs/screen/mall-events?limit=20`。
- Produces: `MallScreenEventService.recent(int limit)`，每条事件含 `eventType,orderNo,productSummary,qty,warehouseName,createTime`。

- [ ] **Step 1: 修改仓库单判定**

`requireOrderWarehouse` 和 `canViewOrder` 同时接受：

```java
boolean warehouseSale = CHANNEL_WAREHOUSE.equals(order.getBusinessChannel());
boolean mallShipment = CHANNEL_MALL.equals(order.getBusinessChannel())
    && order.getWarehouseId() != null;
```

实际仓库 ID 优先取 `order.getWarehouseId()`，旧仓库单回退 `order.getStoreId()`。`WarehouseReturnService.scan` 的原单校验同样允许 `MALL`，并比较 `warehouseId`；错误文案改为“只能退本仓发出的销售单”。

新增测试：`MALL` 单 `warehouseId=91` 时，授权仓管通过；请求 `warehouseId=92` 抛出 403；`WAREHOUSE` 历史单仍按 `storeId` 工作。

- [ ] **Step 2: 保持退货事务不变**

退货仍调用 `saleReturnService.submitReturn`，由原销售单明细和码周期完成数量回退、计费退回、佣金回退和码重新激活。不得新增第二套退货状态机。

- [ ] **Step 3: 实现大屏事件查询**

`MallScreenEventService.recent` 合并两类数据并按时间倒序截取：

- `MALL_IMPORT`：最近 `mall_order` 及其明细，`qty=orderedQty`，`orderNo=externalOrderNo`。
- `MALL_REPORT`：最近 `MALL` 销售单，`qty=totalQty`，`orderNo=orderNo`，同时返回 `externalOrderNo` 和 `warehouseId`。

接口只返回事件，不修改 `ScreenService` 的 KPI。V44 可直接使用 `eventType` 决定颜色和位置。

- [ ] **Step 4: 运行测试**

```bash
cd server && mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest='WarehouseAccessServiceMallTest,WarehouseReturnServiceMallTest' \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: `BUILD SUCCESS`。

---

### Task 6: SKU 净销量报表和来源统一

**Files:**
- Create: `report/SkuSalesReportService.java`
- Modify: `report/ReportController.java`
- Modify: `screen/ScreenService.java`
- Test: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/report/SkuSalesReportServiceTest.java`

**Interfaces:**
- Produces: `GET /fawrs/report/sku-sales?startDate&endDate&channel&keyword`。
- Produces: `GET /fawrs/report/sku-matrix?productCode&startDate&endDate&channel`。
- Produces: `GET /fawrs/report/sku-sales/export`。
- Produces: `int totalNet(List<SkuSalesRow> rows)`、`Map<String, Map<String, Integer>> matrix(List<SkuSalesRow> rows)`。

- [ ] **Step 1: 定义返回行并测试净销量**

```java
public record SkuSalesRow(String productCode, String productName, String brand,
                          String colorName, String sizeName, String barcode,
                          int saleQty, int returnedQty, int netQty) {}
```

单元测试直接验证汇总函数：

```java
var rows = List.of(
    new SkuSalesRow("A1", "鞋垫", "巴图熊", "均色", "26", "B1", 5, 2, 3),
    new SkuSalesRow("A1", "鞋垫", "巴图熊", "均色", "27", "B2", 4, 0, 4)
);
assertThat(service.matrix(rows).get("均色").get("26")).isEqualTo(3);
assertThat(service.totalNet(rows)).isEqualTo(7);
```

- [ ] **Step 2: 实现查询**

先按日期、渠道、商家/门店和 `UserScopeService.applyStoreQuery` 查询未作废销售单 ID，再按每批最多 500 个 ID 查询 `sale_order_item`。日期范围为空时默认最近 30 天，超过 92 天时提示缩小范围。

按 `skuId` 聚合 `qty`、`returnedQty`，净销量为两者之差；商品快照取明细，避免商品改名影响历史。`channel` 为空时汇总所有来源，但返回行保留 `businessChannel` 维度或提供渠道合计，防止把仓库履约数量重复相加。

- [ ] **Step 3: 统一大屏渠道参数**

`ScreenService.stats` 增加可选 `channel`，Controller 透传。`kpi`、`productTop`、`recentOrders` 与现有门店排行使用同一个渠道条件；默认仍为 `STORE`，保持当前门店大屏行为。商城订购数量不得进入这些聚合。

- [ ] **Step 4: 运行测试**

```bash
cd server && mvn -pl ruoyi-modules/fawrs-business -am \
  -Dtest='SkuSalesReportServiceTest' -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: `BUILD SUCCESS`。

---

### Task 7: 管理端商城履约和 SKU 页面

**Files:**
- Create: `admin/src/api/fawrs/mallOrder.ts`
- Create: `admin/src/views/fawrs/mall/index.vue`
- Create: `admin/src/views/fawrs/mall/mallUtils.ts`
- Create: `admin/src/views/fawrs/mall/mallUtils.test.ts`
- Create: `admin/src/views/fawrs/report/sku.vue`
- Modify: `admin/src/views/fawrs/sale/index.vue`
- Modify: `admin/src/api/fawrs/types.ts`

- [ ] **Step 1: 写状态工具测试**

```ts
import { describe, expect, it } from 'vitest';
import { mallStatusLabel } from './mallUtils';

describe('mallStatusLabel', () => {
  it('labels fulfillment only for traceable items', () => {
    expect(mallStatusLabel('PARTIAL_SHIPPED')).toBe('溯源商品部分发货');
    expect(mallStatusLabel('SHIPPED')).toBe('溯源商品已发完');
    expect(mallStatusLabel('CANCELLED')).toBe('未发货已取消');
  });
});
```

实现映射：`PENDING=溯源商品待发货`、`PARTIAL_SHIPPED=溯源商品部分发货`、`SHIPPED=溯源商品已发完`、`CLOSED=未发余量已关闭`、`CANCELLED=未发货已取消`。

- [ ] **Step 2: 实现 API 类型**

`mallOrder.ts` 导出：

```ts
import request from '@/utils/request';
import { AxiosPromise } from 'axios';

export interface MallOrderQuery {
  pageNum: number; pageSize: number; keyword?: string;
  status?: string; storeId?: number;
}
export function pageMallOrders(query: MallOrderQuery): AxiosPromise<any[]> {
  return request({ url: '/fawrs/mall-order/page', method: 'get', params: query });
}

export function getMallOrder(id: number): AxiosPromise<any> {
  return request({ url: `/fawrs/mall-order/${id}`, method: 'get' });
}

export function importMallOrders(file: File): AxiosPromise<any> {
  const data = new FormData(); data.append('file', file);
  return request({
    url: '/fawrs/mall-order/import',
    method: 'post',
    data,
    headers: { 'Content-Type': 'multipart/form-data' }
  });
}

export function cancelMallOrder(id: number, reason: string) {
  return request({ url: `/fawrs/mall-order/${id}/cancel`, method: 'post', data: { reason } });
}

export function closeMallOrderRemainder(id: number, reason: string) {
  return request({ url: `/fawrs/mall-order/${id}/close-remainder`, method: 'post', data: { reason } });
}

export function reprocessMallSkippedRows(batchId: number) {
  return request({ url: `/fawrs/mall-order/batch/${batchId}/reprocess-skipped`, method: 'post' });
}
```

模板下载使用 `responseType: 'blob'` 和 `GET /fawrs/mall-order/import/template`；批次分页与详情分别使用 `GET /fawrs/mall-order/batch/page`、`GET /fawrs/mall-order/batch/{id}`。

- [ ] **Step 3: 实现商城履约页**

页面使用两个页签：

1. **履约订单**：外部订单号、状态、归属门店/店员、订购件数、已发件数、导入时间、操作。详情抽屉展示 SKU 明细、发货批次、异常记录和跳过行；`SHIPPED` 文案后固定提示“仅指 FA 溯源商品”。
2. **导入批次**：文件名、订单数、跳过行数、跳过件数、错误数、操作人、时间；可下载错误/跳过明细并重处理跳过行。

导入成功后刷新列表并展示：新增订单数、重复订单数、跳过行数、跳过件数。取消和关闭余量必须填写原因，使用 `ElMessageBox.prompt`。

- [ ] **Step 4: 拆分销售入口**

`sale/index.vue` 从路由查询参数初始化 `businessChannel`：

```ts
const route = useRoute();
queryParams.businessChannel = (route.query.channel as string) || 'STORE';
```

门店销售菜单默认 `STORE`；商城履约页的“查看商城销售”跳转 `/fawrs/sale?channel=MALL`；仓库入口跳转 `/fawrs/sale?channel=WAREHOUSE` 或现有仓库页。页面保留渠道标签，不把商城订购量显示为销售量。

移除销售页旧的“商城补报”主按钮和逐码导入弹窗入口，避免运营误用 V40 流程；旧 `/fawrs/mall-sale/*` 接口和历史批次保留用于追溯，不删除历史数据。

- [ ] **Step 5: 实现 SKU 销量页**

筛选栏包含日期、渠道、货号/品名/条码和商家/门店。上半部分为货号选择后的颜色 × 尺码矩阵，下半部分为 SKU 排行表；列固定为货号、品名、品牌、颜色、尺码、条码、销量、退货量、净销量。导出按钮调用 `/fawrs/report/sku-sales/export`。

- [ ] **Step 6: 运行前端测试和构建**

```bash
cd admin && npx vitest run src/views/fawrs/mall/mallUtils.test.ts && npm run build:prod
```

Expected: 测试通过，Vite 构建成功。若构建因工作区其他 V41 改动失败，必须记录具体错误，不得回滚这些改动。

---

### Task 8: 手机端商城订单拣货

**Files:**
- Create: `app/src/api/mall.ts`
- Create: `app/src/pages/warehouse/mall-orders.vue`
- Modify: `app/src/pages/warehouse/ship.vue`
- Modify: `app/src/pages.json`
- Modify: `app/src/pages/index/index.vue`

- [ ] **Step 1: 实现 API**

```ts
export interface MallOrderVO {
  id: number;
  externalOrderNo: string;
  status: string;
  salespersonName?: string;
  items: MallOrderItemVO[];
}
export function pageMallOrders(params: { warehouseId?: number; status?: string; keyword?: string }) {
  return request<TableData<MallOrderVO>>({ url: '/store-api/mall/order/page', data: params });
}
export function getMallOrder(id: number) {
  return request<MallOrderDetail>({ url: `/store-api/mall/order/${id}` });
}
export function shipMallOrder(id: number, data: {
  requestId: string; warehouseId: number; contents: string[];
  override?: boolean; overrideReason?: string;
}) {
  return request({ url: `/store-api/mall/order/${id}/ship`, method: 'POST', data });
}
```

若项目 `request` 对 GET 使用 `data` 的约定不同，沿用 `app/src/api/warehouse.ts` 的查询字符串写法。

- [ ] **Step 2: 新增订单选择页**

页面包含仓库选择、外部订单号搜索、状态筛选和订单卡片。卡片显示外部订单号、溯源商品件数、已发件数和状态；点击“扫码拣货”跳转：

```ts
uni.navigateTo({ url: `/pages/warehouse/ship?mallOrderId=${order.id}` });
```

在 `pages.json` 注册 `pages/warehouse/mall-orders`，标题为“商城订单拣货”。

- [ ] **Step 3: 复用扫码发货页**

`ship.vue` 在 `onLoad` 读取 `mallOrderId`：

- 有值：加载订单明细，显示订购/已扫/剩余数量，提交到 `shipMallOrder`。
- 无值：保持现有仓库直发逻辑，提交到 `shipWarehouse`。
- 扫描到订单外 SKU 或超量时展示后端错误；用户勾选“申请异常发货”并填写原因后，携带 `override=true` 和原因重试。
- 成功后清空暂存、刷新订单状态，并展示本次销售单号和件数。

首页仓库区域增加“商城订单拣货”入口，仅企业员工身份显示，复用 `warehouse:ship` 权限判断。

- [ ] **Step 4: 类型检查和双端构建**

```bash
cd app && npm run type-check && npm run build:h5 && npm run build:mp-weixin
```

Expected: 类型检查和构建成功。小程序产物仍为后续微信开发者工具上传使用，不在本计划中执行上传。

---

### Task 9: 全量回归、部署文档和发布包准备

**Files:**
- Create: `deploy/V42-DEPLOY.md`
- Modify: `server/script/sql/fawrs/fawrs-oem-seed.sql`（仅通过生成脚本更新）

- [ ] **Step 1: 运行后端相关测试**

```bash
cd server && mvn -pl ruoyi-modules/fawrs-business -am test
```

Expected: `BUILD SUCCESS`。若存在与 V42 无关的既有失败，记录测试类和错误，不修改无关模块。

- [ ] **Step 2: 构建后端和前端**

```bash
cd server && mvn -pl ruoyi-admin -am -DskipTests package
cd ../admin && npm run build:prod
cd ../app && npm run build:h5 && npm run build:mp-weixin
```

Expected: 生成 `ruoyi-admin.jar`、`admin/dist`、`app/dist/build/h5` 和 `app/dist/build/mp-weixin`。

- [ ] **Step 3: 生成 OEM 种子**

在有临时 MySQL 5.7 构建库的环境执行：

```bash
MYSQL_HOST=127.0.0.1 MYSQL_USER=root MYSQL_PASS='<构建库密码>' MAX_VERSION=42 \
  deploy/gen-oem-seed.sh
```

Expected: `server/script/sql/fawrs/fawrs-oem-seed.sql` 包含 `mall_order`、`warehouse_shipment`、菜单 `9018/9019`。该脚本只重建临时构建库，不得指向生产 RDS。

- [ ] **Step 4: 写部署说明**

`deploy/V42-DEPLOY.md` 必须包含：

1. 备份当前 jar、admin/dist、app-h5 和数据库备份确认。
2. 先执行 `deploy/mall-v42-preflight.sql`，再执行 `V42__mall_order_fulfillment.sql`。
3. 重启 `fawrs-server`，检查 `/prod-api/` 健康检查和启动日志。
4. 替换 admin、H5 和小程序产物；小程序需重新上传、提审。
5. 验收混合订单、分批发货、重复码、异常授权、退货、计费、领奖和 SKU 矩阵。
6. 回滚只回退应用版本；V42 新增表和字段默认保留，禁止直接删表。

- [ ] **Step 5: 对照 spec 做验收**

逐项检查 `docs/superpowers/specs/2026-12-30-sales-source-fulfillment-design.md` 第 12 节的 14 个场景。至少保留以下证据：

- 重复导入不产生第二张履约单；
- 全跳过不产生空单；
- 分批销售单数量之和等于实际扫码数；
- 导入前后钱包流水不变，发货后只扣一次；
- 同一 `requestId` 重试返回原出库结果；
- 商城单退货能定位实际发货仓库；
- 大屏 `MALL_IMPORT` 不进入 KPI，`MALL_REPORT` 进入 KPI。

只有完成实际验证后才能声明 V42 完成；未执行的生产部署、微信支付和真实领奖不得标记为已验证。
