# V44 经营指挥舱 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将门店销售大屏升级为统一数据权限下的单屏经营指挥舱，清楚区分门店、仓库、商城发货、商城导入和退货事件。

**Architecture:** 后端把渠道规范化、销售聚合和统一事件查询拆开；统计继续使用 `sale_order`，退货只进入事件流，商城导入只进入事件流。Admin 保留 Vue 3 + ECharts，以 1920×1080 舞台等比缩放，不引入第二个前端工程。

**Tech Stack:** Java 17、Spring Boot、MyBatis-Plus、MySQL 5.7、Redis、Vue 3、TypeScript、ECharts 6、Vitest、Vite。

## Global Constraints

- 不操作生产 RDS，不部署生产，不修改服务器 `.env`、Nginx 或微信凭证。
- V44 不新增 SQL、表、字段、菜单、权限、环境变量和前端依赖；不重新生成 OEM 种子。
- 所有统计和事件必须保持当前租户隔离，并继续调用 `userScopeService.applyStoreQuery(...)` 或使用等价的 `storeScopeSql(...)`。
- `ALL` 只表示 `STORE + WAREHOUSE + MALL`，不得绕过商家、门店或仓库数据范围。
- 销售 KPI、趋势、TOP、地域和来源占比只统计未作废 `sale_order`；净件数使用 `total_qty - returned_qty`。
- `MALL_IMPORT` 不进入销售聚合；`MALL_REPORT` 进入销售聚合；退货只进入事件流且 `qty` 为负数。
- 趋势按销售单 `biz_date` 统计近 7 个自然日并补零；来源占比固定返回 `STORE/WAREHOUSE/MALL` 三项。
- 事件 `limit` 范围为 1–100，新接口超出范围明确报错；旧 `/mall-events` 保持 1–100 截断行为。
- 前端使用 Node `v22.22.2`；后端测试必须显式设置 `-DskipTests=false -Dmaven.test.skip=false`。
- 不提交未跟踪的 `docs/贝来米支付接口文档-261209.pdf`。
- 每个行为先写失败测试并观察 RED，再写最小实现；不得把未执行的浏览器或生产验证写成已通过。

---

## File Map

| 文件 | 责任 |
|---|---|
| `server/.../screen/ScreenChannel.java` | 渠道规范化、可统计渠道集合 |
| `server/.../screen/ScreenDirection.java` | 事件方向规范化 |
| `server/.../screen/ScreenOrderQuery.java` | 统一销售单渠道条件 |
| `server/.../screen/ScreenSeries.java` | KPI、7 日趋势和来源补零/数值格式 |
| `server/.../screen/ScreenEventView.java` | 统一事件返回模型 |
| `server/.../screen/ScreenEventFeed.java` | 多来源事件排序、截断 |
| `server/.../screen/ScreenEventService.java` | 销售、退货、商城导入事件查询、权限过滤和批量富化 |
| `server/.../screen/ScreenService.java` | 扩展统计聚合 |
| `server/.../screen/ScreenController.java` | 新增 `/events`，保留 `/mall-events` |
| `server/.../mall/service/MallScreenEventService.java` | 删除；由统一事件服务替代 |
| `admin/src/api/fawrs/screen.ts` | V44 类型和请求参数 |
| `admin/src/views/fawrs/screen/screenUtils.ts` | 标签、颜色、金额/件数、占比、缩放和 DPR 纯函数 |
| `admin/src/views/fawrs/screen/components/ScreenPanel.vue` | 统一面板 |
| `admin/src/views/fawrs/screen/components/ScreenChart.vue` | ECharts 生命周期、ResizeObserver 和 DPR 重建 |
| `admin/src/views/fawrs/screen/components/ScreenMap.vue` | 中国地图及省份条形降级 |
| `admin/src/views/fawrs/screen/components/SourceShare.vue` | 三来源净销量占比 |
| `admin/src/views/fawrs/screen/components/EventStream.vue` | 事件方向筛选、列表和悬停暂停 |
| `admin/src/views/fawrs/screen/index.vue` | 指挥舱布局、数据轮询、全屏和错误状态 |
| `deploy/V44-DEPLOY.md`、发布目录 | 无 SQL 的 jar + Admin 升级说明和部署包 |

---

### Task 1: 渠道模型与统计聚合

**Files:**
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/screen/ScreenChannel.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/screen/ScreenOrderQuery.java`
- Create: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/screen/ScreenSeries.java`
- Test: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/screen/ScreenChannelTest.java`
- Test: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/screen/ScreenSeriesTest.java`
- Modify: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/screen/ScreenService.java`

**Interfaces:**
- `ScreenChannel.normalize(String raw)`：空白返回 `ALL`，大小写不敏感，非法值抛 `ServiceException`。
- `ScreenChannel.saleChannels()`：返回不可变渠道列表；`ALL` 返回三项，其他返回一项。
- `ScreenOrderQuery.applyChannel(QueryWrapper<SaleOrder> wrapper, ScreenChannel channel)`：统一追加 `business_channel IN (...)`。
- `ScreenSeries.kpi(Map<String,Object> row)`、`trend7d(LocalDate today, List<Map<String,Object>> rows)`、`sourceAgg(List<Map<String,Object>> rows)`：返回前端稳定字段和两位小数字符串。
- `ScreenService.stats(String channel)`：默认 `ALL`，新增 `warehouseCount/trend7d/sourceAgg`，`storeTop` 行新增 `orgType/orgId/channel`。

- [ ] **Step 1: 写渠道失败测试**

创建 `ScreenChannelTest.java`：

```java
package org.dromara.fawrs.screen;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class ScreenChannelTest {

    @Test
    void blankDefaultsToAllAndNormalizesCase() {
        assertEquals(ScreenChannel.ALL, ScreenChannel.normalize(null));
        assertEquals(ScreenChannel.ALL, ScreenChannel.normalize("  "));
        assertEquals(ScreenChannel.MALL, ScreenChannel.normalize(" mall "));
    }

    @Test
    void allContainsThreeSaleChannels() {
        assertEquals(java.util.List.of("STORE", "WAREHOUSE", "MALL"),
            ScreenChannel.ALL.saleChannels());
        assertEquals(java.util.List.of("STORE"), ScreenChannel.STORE.saleChannels());
    }

    @Test
    void rejectsUnknownChannelInsteadOfSilentlyFallingBack() {
        assertThrows(ServiceException.class, () -> ScreenChannel.normalize("WHOLESALE"));
    }

    @Test
    void allQueryContainsExactlyTheThreeSaleChannels() {
        QueryWrapper<SaleOrder> wrapper = new QueryWrapper<>();

        ScreenOrderQuery.applyChannel(wrapper, ScreenChannel.ALL);

        assertTrue(wrapper.getSqlSegment().contains("business_channel IN"));
        assertEquals(3, wrapper.getParamNameValuePairs().size());
        assertTrue(wrapper.getParamNameValuePairs().containsValue("STORE"));
        assertTrue(wrapper.getParamNameValuePairs().containsValue("WAREHOUSE"));
        assertTrue(wrapper.getParamNameValuePairs().containsValue("MALL"));
    }
}
```

- [ ] **Step 2: 运行并确认 RED**

```bash
cd server
mvn -pl ruoyi-modules/fawrs-business -DskipTests=false -Dmaven.test.skip=false \
  -Dtest=ScreenChannelTest test
```

Expected: 编译失败，提示找不到 `ScreenChannel`。这是预期 RED。

- [ ] **Step 3: 实现渠道与查询条件**

```java
package org.dromara.fawrs.screen;

import org.dromara.common.core.exception.ServiceException;

import java.util.List;
import java.util.Locale;

public enum ScreenChannel {
    ALL(List.of("STORE", "WAREHOUSE", "MALL")),
    STORE(List.of("STORE")),
    WAREHOUSE(List.of("WAREHOUSE")),
    MALL(List.of("MALL"));

    private final List<String> saleChannels;

    ScreenChannel(List<String> saleChannels) {
        this.saleChannels = saleChannels;
    }

    public List<String> saleChannels() {
        return saleChannels;
    }

    public static ScreenChannel normalize(String raw) {
        String value = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (value.isEmpty()) {
            value = "ALL";
        }
        try {
            return valueOf(value);
        } catch (IllegalArgumentException ex) {
            throw new ServiceException("不支持的大屏销售渠道：" + raw);
        }
    }
}
```

```java
package org.dromara.fawrs.screen;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.dromara.fawrs.sales.domain.SaleOrder;

final class ScreenOrderQuery {

    private ScreenOrderQuery() {
    }

    static void applyChannel(QueryWrapper<SaleOrder> wrapper, ScreenChannel channel) {
        wrapper.in("business_channel", channel.saleChannels());
    }
}
```

- [ ] **Step 4: 运行渠道测试并确认 GREEN**

执行 Step 2 的同一命令，Expected: `Tests run: 4, Failures: 0, Errors: 0`。

- [ ] **Step 5: 写聚合序列失败测试**

```java
package org.dromara.fawrs.screen;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

@Tag("dev")
class ScreenSeriesTest {

    @Test
    void sourceAggAlwaysReturnsThreeChannelsInStableOrder() {
        List<Map<String, Object>> rows = List.of(Map.of(
            "channel", "MALL", "orderCount", 2L,
            "netQty", 5L, "totalAmount", new java.math.BigDecimal("100.00")));

        List<Map<String, Object>> result = ScreenSeries.sourceAgg(rows);

        assertEquals(List.of("STORE", "WAREHOUSE", "MALL"),
            result.stream().map(row -> row.get("channel")).toList());
        assertEquals(0L, result.get(0).get("netQty"));
        assertEquals("0.00", result.get(0).get("totalAmount"));
        assertEquals(5L, result.get(2).get("netQty"));
        assertEquals("100.00", result.get(2).get("totalAmount"));
        assertFalse(result.get(0).containsKey("bizDate"));
    }

    @Test
    void trendFillsMissingDatesAndUsesSevenNaturalDays() {
        LocalDate today = LocalDate.of(2026, 12, 30);
        List<Map<String, Object>> rows = List.of(Map.of(
            "bizDate", LocalDate.of(2026, 12, 30), "orderCount", 1L,
            "netQty", 2L, "totalAmount", new java.math.BigDecimal("398.00")));

        List<Map<String, Object>> result = ScreenSeries.trend7d(today, rows);

        assertEquals(7, result.size());
        assertEquals("2026-12-24", result.get(0).get("bizDate"));
        assertEquals("2026-12-30", result.get(6).get("bizDate"));
        assertEquals(0L, result.get(0).get("netQty"));
        assertEquals(2L, result.get(6).get("netQty"));
        assertFalse(result.get(0).containsKey("channel"));
    }
}
```

- [ ] **Step 6: 运行并确认 RED**

```bash
cd server
mvn -pl ruoyi-modules/fawrs-business -DskipTests=false -Dmaven.test.skip=false \
  -Dtest=ScreenSeriesTest test
```

Expected: 编译失败，提示找不到 `ScreenSeries`。

- [ ] **Step 7: 实现稳定聚合序列**

```java
package org.dromara.fawrs.screen;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class ScreenSeries {

    private static final List<String> CHANNELS = List.of("STORE", "WAREHOUSE", "MALL");

    private ScreenSeries() {
    }

    static Map<String, Object> kpi(Map<String, Object> row) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("orderCount", longValue(row == null ? null : row.get("orderCount")));
        result.put("netQty", longValue(row == null ? null : row.get("netQty")));
        result.put("totalAmount", amount(row == null ? null : row.get("totalAmount")));
        return result;
    }

    static List<Map<String, Object>> sourceAgg(List<Map<String, Object>> rows) {
        Map<String, Map<String, Object>> byChannel = new LinkedHashMap<>();
        for (String channel : CHANNELS) {
            byChannel.put(channel, sourceRow(channel, Map.of()));
        }
        for (Map<String, Object> row : rows) {
            String channel = String.valueOf(row.get("channel"));
            if (byChannel.containsKey(channel)) {
                byChannel.put(channel, sourceRow(channel, row));
            }
        }
        return new ArrayList<>(byChannel.values());
    }

    static List<Map<String, Object>> trend7d(LocalDate today, List<Map<String, Object>> rows) {
        Map<String, Map<String, Object>> byDate = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            Object value = row.get("bizDate");
            String date = value == null ? "" : value.toString().substring(0, 10);
            byDate.put(date, trendRow(date, row));
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (int offset = 6; offset >= 0; offset--) {
            String date = today.minusDays(offset).toString();
            result.add(byDate.getOrDefault(date, trendRow(date, Map.of())));
        }
        return result;
    }

    private static Map<String, Object> sourceRow(String channel, Map<String, Object> row) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("channel", channel);
        result.put("orderCount", longValue(row.get("orderCount")));
        result.put("netQty", longValue(row.get("netQty")));
        result.put("totalAmount", amount(row.get("totalAmount")));
        return result;
    }

    private static Map<String, Object> trendRow(String date, Map<String, Object> row) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("bizDate", date);
        result.put("orderCount", longValue(row.get("orderCount")));
        result.put("netQty", longValue(row.get("netQty")));
        result.put("totalAmount", amount(row.get("totalAmount")));
        return result;
    }

    private static long longValue(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    private static String amount(Object value) {
        if (value == null) {
            return "0.00";
        }
        return new BigDecimal(value.toString()).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
```

- [ ] **Step 8: 运行聚合测试并确认 GREEN**

Expected: `Tests run: 2, Failures: 0, Errors: 0`。

- [ ] **Step 9: 扩展 ScreenService**

将 `stats` 的渠道解析改为：

```java
ScreenChannel screenChannel = ScreenChannel.normalize(channel);
String normalizedChannel = screenChannel.name();
```

在结果 Map 中按以下键写入：

```java
result.put("channel", normalizedChannel);
result.put("today", ScreenSeries.kpi(kpi(today, scope, screenChannel)));
result.put("total", ScreenSeries.kpi(kpi(null, scope, screenChannel)));
result.put("storeCount", storeMap.values().stream()
    .filter(store -> Store.ORG_STORE.equals(store.getOrgType())).count());
result.put("warehouseCount", storeMap.values().stream()
    .filter(store -> Store.ORG_WAREHOUSE.equals(store.getOrgType())).count());
result.put("provinceAgg", provinceAgg(today, storeMap, scope, screenChannel));
result.put("storeTop", storeTop(today, storeMap, scope, screenChannel));
result.put("productTop", productTop(today, scope, screenChannel));
result.put("recentOrders", recentOrders(storeMap, scope, screenChannel));
result.put("trend7d", ScreenSeries.trend7d(today, trendRows(scope, screenChannel, today)));
result.put("sourceAgg", ScreenSeries.sourceAgg(sourceRows(today, scope, screenChannel)));
```

把 `kpi`、`provinceAgg`、`storeTop`、`storeAggRows`、`productTop`、`recentOrders` 的 `String channel` 参数统一替换为 `ScreenChannel channel`，并将所有 `.eq("business_channel", channel)` 或 `.eq(SaleOrder::getBusinessChannel, channel)` 替换为：

```java
ScreenOrderQuery.applyChannel(qw, channel);
```

其中 `productTop` 与 `recentOrders` 改用 `QueryWrapper<SaleOrder>`；`productTop` 只查询 ID：

```java
QueryWrapper<SaleOrder> orderWrapper = new QueryWrapper<SaleOrder>()
    .select("id")
    .eq("biz_date", bizDate)
    .ne("status", "voided");
ScreenOrderQuery.applyChannel(orderWrapper, channel);
userScopeService.applyStoreQuery(orderWrapper, "merchant_id", "store_id", scope);
```

`storeAggRows` 的 select 和 group by 改为：

```java
.select("store_id AS storeId", "business_channel AS channel",
    "COUNT(*) AS orderCount",
    "SUM(total_qty - returned_qty) AS netQty",
    "IFNULL(SUM(total_amount),0) AS totalAmount")
.eq("biz_date", bizDate)
.ne("status", "voided")
.groupBy("store_id", "business_channel");
```

`storeTop` 每行增加：

```java
String rowChannel = String.valueOf(row.get("channel"));
item.put("orgId", row.get("storeId"));
item.put("orgType", store == null
    ? ("WAREHOUSE".equals(rowChannel) ? Store.ORG_WAREHOUSE : Store.ORG_STORE)
    : store.getOrgType());
item.put("channel", rowChannel);
```

新增两个查询方法：

```java
private List<Map<String, Object>> trendRows(UserScope scope, ScreenChannel channel, LocalDate today) {
    QueryWrapper<SaleOrder> qw = new QueryWrapper<SaleOrder>()
        .select("biz_date AS bizDate", "COUNT(*) AS orderCount",
            "IFNULL(SUM(total_qty - returned_qty),0) AS netQty",
            "IFNULL(SUM(total_amount),0) AS totalAmount")
        .ge("biz_date", today.minusDays(6))
        .le("biz_date", today)
        .ne("status", "voided")
        .groupBy("biz_date")
        .orderByAsc("biz_date");
    ScreenOrderQuery.applyChannel(qw, channel);
    userScopeService.applyStoreQuery(qw, "merchant_id", "store_id", scope);
    return saleOrderMapper.selectMaps(qw);
}

private List<Map<String, Object>> sourceRows(LocalDate today, UserScope scope, ScreenChannel channel) {
    QueryWrapper<SaleOrder> qw = new QueryWrapper<SaleOrder>()
        .select("business_channel AS channel", "COUNT(*) AS orderCount",
            "IFNULL(SUM(total_qty - returned_qty),0) AS netQty",
            "IFNULL(SUM(total_amount),0) AS totalAmount")
        .eq("biz_date", today)
        .ne("status", "voided")
        .groupBy("business_channel");
    ScreenOrderQuery.applyChannel(qw, channel);
    userScopeService.applyStoreQuery(qw, "merchant_id", "store_id", scope);
    return saleOrderMapper.selectMaps(qw);
}
```

- [ ] **Step 10: 运行定向测试和模块编译**

```bash
cd server
mvn -pl ruoyi-modules/fawrs-business -DskipTests=false -Dmaven.test.skip=false \
  -Dtest=ScreenChannelTest,ScreenSeriesTest test
```

Expected: 4 个渠道/查询测试和 2 个序列测试全部通过，主代码编译成功。

- [ ] **Step 11: 提交**

```bash
git add server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/screen \
  server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/screen
git commit -m "feat: 扩展经营指挥舱销售统计口径"
```

---

### Task 2: 统一销售、退货与商城导入事件

**Files:**
- Create: `ScreenDirection.java`
- Create: `ScreenEventView.java`
- Create: `ScreenEventFeed.java`
- Create: `ScreenEventService.java`
- Test: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/screen/ScreenEventFeedTest.java`
- Test: `server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/screen/ScreenEventServiceTest.java`
- Modify: `ScreenController.java`
- Delete: `server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/mall/service/MallScreenEventService.java`

**Interfaces:**
- `ScreenDirection.normalize(String raw)`：接受 `ALL/SALE/RETURN/IMPORT`，空白为 `ALL`，非法值抛 `ServiceException`。
- `ScreenEventView`：JSON 字段固定为 `eventKey/eventType/channel/direction/orderNo/returnNo/externalOrderNo/orderId/orgName/warehouseId/warehouseName/operatorName/productSummary/qty/totalAmount/createTime`。
- `ScreenEventFeed.merge(int limit, List<List<ScreenEventView>> groups)`：按 `createTime` 倒序合并，空时间排最后，时间相同时按 `eventKey` 排序，最后截断。
- `ScreenEventService.recent(String channel, int limit, String direction)`：新事件接口唯一入口；`limit` 必须为 1–100。
- `GET /fawrs/screen/events?channel=ALL&limit=30&direction=ALL`：沿用 `fawrs:screen:stats` 权限。
- `GET /fawrs/screen/mall-events?limit=20`：保留，等价于 `channel=MALL,direction=ALL`，并保留旧的超限截断。

- [ ] **Step 1: 写事件合并和参数失败测试**

```java
package org.dromara.fawrs.screen;

import org.dromara.common.core.exception.ServiceException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("dev")
class ScreenEventFeedTest {

    private ScreenEventView event(String key, LocalDateTime time) {
        return new ScreenEventView(key, "STORE_REPORT", "STORE", "SALE",
            "XS" + key, null, null, 1L, "门店", null, null, "张三",
            "鞋垫 均色/26 ×1", 1, null, time);
    }

    @Test
    void mergesGroupsByTimeAndAppliesGlobalLimit() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 30, 20, 0);
        List<ScreenEventView> first = List.of(
            event("A", now.minusMinutes(1)), event("C", now.minusMinutes(3)));
        List<ScreenEventView> second = List.of(
            event("B", now.minusMinutes(2)), event("D", now.minusMinutes(4)));

        List<ScreenEventView> result = ScreenEventFeed.merge(3, List.of(first, second));

        assertEquals(List.of("A", "B", "C"),
            result.stream().map(ScreenEventView::eventKey).toList());
    }

    @Test
    void rejectsInvalidDirectionAndLimit() {
        assertThrows(ServiceException.class, () -> ScreenDirection.normalize("REFUND"));
        assertThrows(ServiceException.class,
            () -> ScreenEventService.validateLimit(0));
        assertThrows(ServiceException.class,
            () -> ScreenEventService.validateLimit(101));
    }
}
```

- [ ] **Step 2: 运行并确认 RED**

```bash
cd server
mvn -pl ruoyi-modules/fawrs-business -DskipTests=false -Dmaven.test.skip=false \
  -Dtest=ScreenEventFeedTest test
```

Expected: 编译失败，提示找不到 `ScreenDirection`、`ScreenEventView`、`ScreenEventFeed`、`ScreenEventService`。

- [ ] **Step 3: 实现方向、事件模型和合并器**

```java
package org.dromara.fawrs.screen;

import org.dromara.common.core.exception.ServiceException;

import java.util.Locale;

public enum ScreenDirection {
    ALL, SALE, RETURN, IMPORT;

    public static ScreenDirection normalize(String raw) {
        String value = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (value.isEmpty()) {
            value = "ALL";
        }
        try {
            return valueOf(value);
        } catch (IllegalArgumentException ex) {
            throw new ServiceException("不支持的大屏事件方向：" + raw);
        }
    }
}
```

```java
package org.dromara.fawrs.screen;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record ScreenEventView(
    String eventKey,
    String eventType,
    String channel,
    String direction,
    String orderNo,
    String returnNo,
    String externalOrderNo,
    Long orderId,
    String orgName,
    Long warehouseId,
    String warehouseName,
    String operatorName,
    String productSummary,
    int qty,
    BigDecimal totalAmount,
    LocalDateTime createTime
) {
}
```

```java
package org.dromara.fawrs.screen;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

final class ScreenEventFeed {

    private ScreenEventFeed() {
    }

    static List<ScreenEventView> merge(int limit, List<List<ScreenEventView>> groups) {
        return groups.stream()
            .flatMap(List::stream)
            .sorted(Comparator
                .comparing(ScreenEventView::createTime,
                    Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(ScreenEventView::eventKey))
            .limit(limit)
            .toList();
    }
}
```

- [ ] **Step 4: 写退货权限与负数事件失败测试**

在 `ScreenEventServiceTest` 中使用 Mockito，不连接数据库：

```java
package org.dromara.fawrs.screen;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.fawrs.mall.mapper.MallOrderItemMapper;
import org.dromara.fawrs.mall.mapper.MallOrderMapper;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleReturnItem;
import org.dromara.fawrs.sales.domain.SaleReturnOrder;
import org.dromara.fawrs.sales.mapper.SaleOrderItemMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnItemMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnOrderMapper;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class ScreenEventServiceTest {

    @Mock private MallOrderMapper mallOrderMapper;
    @Mock private MallOrderItemMapper mallOrderItemMapper;
    @Mock private SaleOrderMapper saleOrderMapper;
    @Mock private SaleOrderItemMapper saleOrderItemMapper;
    @Mock private SaleReturnOrderMapper returnOrderMapper;
    @Mock private SaleReturnItemMapper returnItemMapper;
    @Mock private StoreMapper storeMapper;
    @Mock private UserScopeService userScopeService;

    private ScreenEventService service;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, SaleOrder.class);
        TableInfoHelper.initTableInfo(assistant, SaleReturnOrder.class);
    }

    @BeforeEach
    void setUp() {
        service = new ScreenEventService(mallOrderMapper, mallOrderItemMapper,
            saleOrderMapper, saleOrderItemMapper, returnOrderMapper, returnItemMapper,
            storeMapper, userScopeService);
    }

    @Test
    void returnEventUsesOriginalOrderScopeAndNegativeQuantity() {
        UserScope scope = UserScope.of(Set.of(11L), Set.of(22L), Set.of(11L));
        when(userScopeService.current()).thenReturn(scope);
        when(userScopeService.storeScopeSql(any(), anyString(), anyString()))
            .thenReturn("(merchant_id in (11) or store_id in (22))");

        SaleReturnOrder returnOrder = new SaleReturnOrder();
        returnOrder.setId(901L);
        returnOrder.setOrderId(101L);
        returnOrder.setReturnNo("TH901");
        returnOrder.setTotalQty(2);
        returnOrder.setTotalAmount(new BigDecimal("398.00"));
        returnOrder.setOperatorName("李四");
        returnOrder.setCreateTime(LocalDateTime.of(2026, 12, 30, 20, 0));
        when(returnOrderMapper.selectList(any())).thenReturn(List.of(returnOrder));

        SaleOrder order = new SaleOrder();
        order.setId(101L);
        order.setOrderNo("XS101");
        order.setMerchantId(11L);
        order.setStoreId(22L);
        order.setBusinessChannel("STORE");
        when(saleOrderMapper.selectList(any())).thenReturn(List.of(order));

        SaleReturnItem item = new SaleReturnItem();
        item.setProductName("鞋垫");
        item.setColorName("均色");
        item.setSizeName("26");
        item.setQty(2);
        when(returnItemMapper.selectList(any())).thenReturn(List.of(item));

        Store store = new Store();
        store.setId(22L);
        store.setName("杭州一号店");
        when(storeMapper.selectList(any())).thenReturn(List.of(store));

        List<ScreenEventView> result = service.recent("STORE", 30, "RETURN");

        assertEquals(1, result.size());
        ScreenEventView event = result.get(0);
        assertEquals("STORE_RETURN", event.eventType());
        assertEquals("RETURN", event.direction());
        assertEquals(-2, event.qty());
        assertEquals("-398.00", event.totalAmount().toPlainString());
        assertEquals("XS101", event.orderNo());
        assertEquals("TH901", event.returnNo());
        assertEquals("杭州一号店", event.orgName());
        assertTrue(event.productSummary().contains("鞋垫 均色/26 ×2"));

        ArgumentCaptor<QueryWrapper<SaleReturnOrder>> captor = ArgumentCaptor.forClass(QueryWrapper.class);
        org.mockito.Mockito.verify(returnOrderMapper).selectList(captor.capture());
        assertTrue(captor.getValue().getSqlSegment().contains("select id from sale_order"));
        assertTrue(captor.getValue().getSqlSegment().contains("merchant_id in (11)"));
    }
}
```

注意：`ScreenEventService` 对原销售单再次调用 `applyStoreQuery` 时，Mockito 空实现不会改变 wrapper；测试的权限断言落在退货单的 `inSql` 上。生产实现不得省略这层原始单条件。

- [ ] **Step 5: 运行并确认 RED**

```bash
cd server
mvn -pl ruoyi-modules/fawrs-business -DskipTests=false -Dmaven.test.skip=false \
  -Dtest=ScreenEventServiceTest test
```

Expected: 仍因 `ScreenEventService` 不存在而编译失败；完成 Step 3 后则因构造器和查询行为未实现而失败。

- [ ] **Step 6: 实现统一事件服务**

类必须使用 `@Service`、`@RequiredArgsConstructor`，并按以下顺序声明依赖，与测试构造器保持一致：

```java
private final MallOrderMapper mallOrderMapper;
private final MallOrderItemMapper mallOrderItemMapper;
private final SaleOrderMapper saleOrderMapper;
private final SaleOrderItemMapper saleOrderItemMapper;
private final SaleReturnOrderMapper returnOrderMapper;
private final SaleReturnItemMapper returnItemMapper;
private final StoreMapper storeMapper;
private final UserScopeService userScopeService;
```

再实现参数校验和主流程：

```java
public static int validateLimit(int limit) {
    if (limit < 1 || limit > 100) {
        throw new ServiceException("事件条数必须在1到100之间");
    }
    return limit;
}

public List<ScreenEventView> recent(String channel, int limit, String direction) {
    ScreenChannel screenChannel = ScreenChannel.normalize(channel);
    ScreenDirection screenDirection = ScreenDirection.normalize(direction);
    int size = validateLimit(limit);
    UserScope scope = userScopeService.current();
    List<List<ScreenEventView>> groups = new ArrayList<>();
    if (screenDirection == ScreenDirection.ALL || screenDirection == ScreenDirection.SALE) {
        groups.add(saleEvents(screenChannel, size, scope));
    }
    if (screenDirection == ScreenDirection.ALL || screenDirection == ScreenDirection.RETURN) {
        groups.add(returnEvents(screenChannel, size, scope));
    }
    if ((screenDirection == ScreenDirection.ALL || screenDirection == ScreenDirection.IMPORT)
        && (screenChannel == ScreenChannel.ALL || screenChannel == ScreenChannel.MALL)) {
        groups.add(importEvents(size, scope));
    }
    return ScreenEventFeed.merge(size, groups);
}
```

销售事件使用 `QueryWrapper<SaleOrder>`，必须同时带渠道、权限和条数：

```java
QueryWrapper<SaleOrder> wrapper = new QueryWrapper<SaleOrder>()
    .ne("status", "voided")
    .orderByDesc("id")
    .last("limit " + size);
ScreenOrderQuery.applyChannel(wrapper, channel);
userScopeService.applyStoreQuery(wrapper, "merchant_id", "store_id", scope);
List<SaleOrder> orders = saleOrderMapper.selectList(wrapper);
```

批量加载 `SaleOrderItem`、组织和仓库后，逐单映射：

```java
String eventType = order.getBusinessChannel() + "_REPORT";
String channelName = order.getBusinessChannel();
ScreenEventView event = new ScreenEventView(
    "SALE:" + order.getId(), eventType, channelName, "SALE",
    order.getOrderNo(), null, order.getExternalOrderNo(), order.getId(),
    orgName(order, stores), order.getWarehouseId(), warehouseName(order, stores),
    order.getReportOperatorName(), saleSummary(items),
    order.getTotalQty() == null ? 0 : order.getTotalQty(),
    order.getTotalAmount(), order.getCreateTime());
```

退货事件先用原销售单 ID 子查询限制渠道与数据范围，再按退货 ID 倒序取最多 `size` 条：

```java
String channelSql = channel.saleChannels().stream()
    .map(value -> "'" + value + "'")
    .collect(Collectors.joining(","));
String scopeSql = scope.all() ? "1 = 1"
    : userScopeService.storeScopeSql(scope, "merchant_id", "store_id");
QueryWrapper<SaleReturnOrder> wrapper = new QueryWrapper<SaleReturnOrder>()
    .inSql("order_id", "select id from sale_order where business_channel in ("
        + channelSql + ") and " + scopeSql)
    .orderByDesc("id")
    .last("limit " + size);
List<SaleReturnOrder> returns = returnOrderMapper.selectList(wrapper);
```

随后批量加载原销售单，并对原单再次应用 `applyStoreQuery`。跳过找不到原单或原单渠道不在当前筛选内的记录。每个退货单映射为：

```java
new ScreenEventView(
    "RETURN:" + returnOrder.getId(),
    order.getBusinessChannel() + "_RETURN",
    order.getBusinessChannel(),
    "RETURN",
    order.getOrderNo(),
    returnOrder.getReturnNo(),
    order.getExternalOrderNo(),
    order.getId(),
    orgName(order, stores),
    order.getWarehouseId(),
    warehouseName(order, stores),
    returnOrder.getOperatorName(),
    returnSummary(items),
    -Math.abs(returnOrder.getTotalQty() == null ? 0 : returnOrder.getTotalQty()),
    returnOrder.getTotalAmount() == null ? null : returnOrder.getTotalAmount().abs().negate(),
    returnOrder.getCreateTime())
```

商城导入只查 `MallOrder`，使用 `QueryWrapper<MallOrder>`、`applyStoreQuery(wrapper, "merchant_id", "store_id", scope)`、`orderByDesc("id")` 和 `limit`；批量加载 `MallOrderItem` 与组织后映射：

```java
new ScreenEventView(
    "IMPORT:" + order.getId(), "MALL_IMPORT", "MALL", "IMPORT",
    order.getExternalOrderNo(), null, order.getExternalOrderNo(), null,
    store == null ? "未知门店" : store.getName(), null, null, null,
    mallSummary(items),
    items.stream().mapToInt(MallOrderItem::getOrderedQty).sum(),
    null, order.getCreateTime())
```

商品摘要沿用旧规则：最多三项，每项为 `品名 颜色/尺码 ×数量`，多项用中文分号连接；空品名回退货号。组织与仓库名称全部通过一次 `StoreMapper.selectList(in(id, ids))` 批量读取，禁止逐单查询。

- [ ] **Step 7: 更新 Controller 并删除旧服务**

```java
private final ScreenService screenService;
private final ScreenEventService screenEventService;

@GetMapping("/events")
public R<List<ScreenEventView>> events(
    @RequestParam(required = false) String channel,
    @RequestParam(defaultValue = "30") int limit,
    @RequestParam(required = false) String direction) {
    return R.ok(screenEventService.recent(channel, limit, direction));
}

@GetMapping("/mall-events")
public R<List<ScreenEventView>> mallEvents(
    @RequestParam(defaultValue = "20") int limit) {
    int safeLimit = Math.max(1, Math.min(100, limit));
    return R.ok(screenEventService.recent("MALL", safeLimit, "ALL"));
}
```

删除 `MallScreenEventService.java`；全仓搜索确认没有其他 Java 引用。

- [ ] **Step 8: 运行测试**

```bash
cd server
mvn -pl ruoyi-modules/fawrs-business -DskipTests=false -Dmaven.test.skip=false \
  -Dtest=ScreenEventFeedTest,ScreenEventServiceTest test
```

Expected: 全部通过。若 MyBatis Lambda 元数据报错，在测试的 `@BeforeAll` 中补充 `MallOrder`、`MallOrderItem`、`SaleOrderItem`、`SaleReturnItem` 的 `TableInfoHelper.initTableInfo`，不要删除断言。

- [ ] **Step 9: 提交**

```bash
git add -A server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/screen \
  server/ruoyi-modules/fawrs-business/src/main/java/org/dromara/fawrs/mall/service/MallScreenEventService.java \
  server/ruoyi-modules/fawrs-business/src/test/java/org/dromara/fawrs/screen
git commit -m "feat: 统一经营大屏销售退货与导入事件"
```

---

### Task 3: Admin 接口类型与展示工具

**Files:**
- Modify: `admin/src/api/fawrs/screen.ts`
- Create: `admin/src/views/fawrs/screen/screenUtils.ts`
- Test: `admin/src/views/fawrs/screen/screenUtils.test.ts`

**Interfaces:**
- `getScreenStats(channel: ScreenChannel = 'ALL'): AxiosPromise<ScreenStats>`
- `getScreenEvents(params: ScreenEventQuery): AxiosPromise<ScreenEvent[]>`
- `ScreenStats.trend7d/sourceAgg/warehouseCount` 为必填。
- `filterEvents(events, direction)`、`formatEventQty(qty, direction)`、`sourceSharePercents(items)`、`stageScale(width,height)`、`chartPixelRatio(dpr,scale)` 为纯函数。

- [ ] **Step 1: 写工具失败测试**

```typescript
import { describe, expect, it } from 'vitest';
import {
  chartPixelRatio,
  channelLabel,
  eventTypeLabel,
  filterEvents,
  formatEventQty,
  sourceSharePercents,
  stageScale
} from './screenUtils';
import type { ScreenEvent, ScreenSourceAgg } from '@/api/fawrs/screen';

function event(eventKey: string, direction: ScreenEvent['direction']): ScreenEvent {
  return {
    eventKey,
    eventType: direction === 'IMPORT' ? 'MALL_IMPORT' : 'STORE_REPORT',
    channel: 'STORE',
    direction,
    orderNo: eventKey,
    returnNo: null,
    externalOrderNo: null,
    orderId: 1,
    orgName: '杭州一号店',
    warehouseId: null,
    warehouseName: null,
    operatorName: '张三',
    productSummary: '鞋垫 均色/26 ×1',
    qty: direction === 'RETURN' ? -1 : 1,
    totalAmount: '100.00',
    createTime: '2026-12-30 20:00:00'
  };
}

describe('screenUtils', () => {
  it('labels channels and event types in operator language', () => {
    expect(channelLabel('ALL')).toBe('全部来源');
    expect(channelLabel('WAREHOUSE')).toBe('企业仓库');
    expect(eventTypeLabel('MALL_IMPORT')).toBe('商城导入');
    expect(eventTypeLabel('WAREHOUSE_RETURN')).toBe('仓库退货');
  });

  it('filters events by direction without mutating the source list', () => {
    const events = [event('1', 'SALE'), event('2', 'RETURN'), event('3', 'IMPORT')];
    expect(filterEvents(events, 'ALL')).toHaveLength(3);
    expect(filterEvents(events, 'RETURN').map((item) => item.eventKey)).toEqual(['2']);
    expect(events).toHaveLength(3);
  });

  it('formats sale, return and import quantities with correct signs', () => {
    expect(formatEventQty(2, 'SALE')).toBe('+2');
    expect(formatEventQty(2, 'RETURN')).toBe('-2');
    expect(formatEventQty(-3, 'RETURN')).toBe('-3');
    expect(formatEventQty(3, 'IMPORT')).toBe('3');
  });

  it('shares positive net quantities and keeps negative values at zero width', () => {
    const items: ScreenSourceAgg[] = [
      { channel: 'STORE', orderCount: 1, netQty: 20, totalAmount: '0' },
      { channel: 'WAREHOUSE', orderCount: 1, netQty: 10, totalAmount: '0' },
      { channel: 'MALL', orderCount: 1, netQty: 10, totalAmount: '0' }
    ];
    expect(sourceSharePercents(items)).toEqual({ STORE: 50, WAREHOUSE: 25, MALL: 25 });
    items[0].netQty = -5;
    expect(sourceSharePercents(items)).toEqual({ STORE: 0, WAREHOUSE: 50, MALL: 50 });
  });

  it('scales the design stage and caps chart pixel ratio at two', () => {
    expect(stageScale(1920, 1080)).toBe(1);
    expect(stageScale(3840, 2160)).toBe(2);
    expect(stageScale(1366, 768)).toBeCloseTo(0.7109, 3);
    expect(chartPixelRatio(1, 2)).toBe(2);
    expect(chartPixelRatio(3, 1)).toBe(2);
  });
});
```

- [ ] **Step 2: 运行并确认 RED**

```bash
export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
cd admin
npx vitest run src/views/fawrs/screen/screenUtils.test.ts
```

Expected: 测试失败，提示无法解析 `./screenUtils`。

- [ ] **Step 3: 扩展 API 类型**

将 `admin/src/api/fawrs/screen.ts` 完整替换为：

```typescript
import request from '@/utils/request';
import { AxiosPromise } from 'axios';

export type ScreenChannel = 'ALL' | 'STORE' | 'WAREHOUSE' | 'MALL';
export type ScreenDirection = 'ALL' | 'SALE' | 'RETURN' | 'IMPORT';

export interface ScreenKpi {
  orderCount: number;
  netQty: number;
  totalAmount: string;
}

export interface ScreenProvince {
  name: string;
  value: number;
}

export interface ScreenStoreTop {
  storeName: string;
  orgId: number;
  orgType: 'STORE' | 'WAREHOUSE';
  channel: Exclude<ScreenChannel, 'ALL'>;
  netQty: number;
  amount: string;
  orderCount: number;
}

export interface ScreenProductTop {
  productCode: string;
  productName: string;
  netQty: number;
}

export interface ScreenRecentOrder {
  id: number;
  orderNo: string;
  storeName: string;
  totalQty: number;
  totalAmount: string;
  source: string;
  createTime: string;
}

export interface ScreenTrendPoint {
  bizDate: string;
  orderCount: number;
  netQty: number;
  totalAmount: string;
}

export interface ScreenSourceAgg {
  channel: Exclude<ScreenChannel, 'ALL'>;
  orderCount: number;
  netQty: number;
  totalAmount: string;
}

export interface ScreenStats {
  channel: ScreenChannel;
  today: ScreenKpi;
  total: ScreenKpi;
  storeCount: number;
  warehouseCount: number;
  provinceAgg: ScreenProvince[];
  storeTop: ScreenStoreTop[];
  productTop: ScreenProductTop[];
  recentOrders: ScreenRecentOrder[];
  trend7d: ScreenTrendPoint[];
  sourceAgg: ScreenSourceAgg[];
}

export interface ScreenEvent {
  eventKey: string;
  eventType: string;
  channel: Exclude<ScreenChannel, 'ALL'>;
  direction: Exclude<ScreenDirection, 'ALL'>;
  orderNo: string | null;
  returnNo: string | null;
  externalOrderNo: string | null;
  orderId: number | null;
  orgName: string | null;
  warehouseId: number | null;
  warehouseName: string | null;
  operatorName: string | null;
  productSummary: string | null;
  qty: number;
  totalAmount: string | null;
  createTime: string;
}

export interface ScreenEventQuery {
  channel?: ScreenChannel;
  limit?: number;
  direction?: ScreenDirection;
}

export function getScreenStats(channel: ScreenChannel = 'ALL'): AxiosPromise<ScreenStats> {
  return request({
    url: '/fawrs/screen/stats',
    method: 'get',
    params: { channel }
  });
}

export function getScreenEvents(params: ScreenEventQuery): AxiosPromise<ScreenEvent[]> {
  return request({
    url: '/fawrs/screen/events',
    method: 'get',
    params
  });
}
```

- [ ] **Step 4: 实现纯函数**

```typescript
import type { ScreenChannel, ScreenDirection, ScreenEvent, ScreenSourceAgg } from '@/api/fawrs/screen';

export const CHANNEL_OPTIONS: { value: ScreenChannel; label: string }[] = [
  { value: 'ALL', label: '全部来源' },
  { value: 'STORE', label: '门店上报' },
  { value: 'WAREHOUSE', label: '仓库发货' },
  { value: 'MALL', label: '商城履约' }
];

const CHANNEL_LABELS: Record<string, string> = {
  ALL: '全部来源',
  STORE: '门店销售',
  WAREHOUSE: '企业仓库',
  MALL: '商城履约'
};

const EVENT_LABELS: Record<string, string> = {
  STORE_REPORT: '门店销售',
  WAREHOUSE_REPORT: '仓库发货',
  MALL_REPORT: '商城上报',
  STORE_RETURN: '门店退货',
  WAREHOUSE_RETURN: '仓库退货',
  MALL_RETURN: '商城退货',
  MALL_IMPORT: '商城导入'
};

export const EVENT_COLORS: Record<string, string> = {
  STORE_REPORT: '#87E8D0',
  STORE_RETURN: '#C4A7E7',
  WAREHOUSE_REPORT: '#E8C468',
  WAREHOUSE_RETURN: '#C4A7E7',
  MALL_REPORT: '#FF7B72',
  MALL_RETURN: '#C4A7E7',
  MALL_IMPORT: '#6EA8FE'
};

export function channelLabel(channel?: string): string {
  return CHANNEL_LABELS[channel || ''] || channel || '未知来源';
}

export function eventTypeLabel(eventType?: string): string {
  return EVENT_LABELS[eventType || ''] || eventType || '业务事件';
}

export function filterEvents(events: ScreenEvent[], direction: ScreenDirection): ScreenEvent[] {
  if (direction === 'ALL') {
    return [...events];
  }
  return events.filter((event) => event.direction === direction);
}

export function formatEventQty(qty: number, direction: ScreenEvent['direction']): string {
  const value = Number(qty || 0);
  if (direction === 'RETURN') {
    return String(value > 0 ? -value : value);
  }
  return direction === 'SALE' ? `+${value}` : String(value);
}

export function sourceSharePercents(items: ScreenSourceAgg[]): Record<string, number> {
  const positive = items.map((item) => Math.max(0, Number(item.netQty) || 0));
  const total = positive.reduce((sum, value) => sum + value, 0);
  return Object.fromEntries(items.map((item, index) => [
    item.channel,
    total <= 0 ? 0 : Math.round((positive[index] / total) * 1000) / 10
  ]));
}

export function stageScale(width: number, height: number): number {
  return Math.min(width / 1920, height / 1080);
}

export function chartPixelRatio(devicePixelRatio: number, scale: number): number {
  return Math.min(2, Math.max(devicePixelRatio || 1, scale));
}

export function formatAmount(value?: string | number | null): string {
  const number = Number(value || 0);
  return Number.isFinite(number) ? number.toFixed(2) : '0.00';
}
```

- [ ] **Step 5: 运行测试并确认 GREEN**

Expected: 5 个 `it` 全部通过。

- [ ] **Step 6: 类型检查**

```bash
export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
cd admin
npx vue-tsc --noEmit
```

Expected: 无 TypeScript 错误；若旧代码存在与本次无关的错误，记录完整错误并只修复 `screen.ts`、`screenUtils.ts` 相关错误。

- [ ] **Step 7: 提交**

```bash
git add admin/src/api/fawrs/screen.ts admin/src/views/fawrs/screen
git commit -m "feat: 增加经营指挥舱前端数据模型"
```

---

### Task 4: 面板、图表、地图和来源占比组件

**Files:**
- Create: `admin/src/views/fawrs/screen/components/ScreenPanel.vue`
- Create: `admin/src/views/fawrs/screen/components/ScreenChart.vue`
- Create: `admin/src/views/fawrs/screen/components/SourceShare.vue`
- Create: `admin/src/views/fawrs/screen/components/ScreenMap.vue`
- Create: `admin/src/views/fawrs/screen/components/ScreenMapFallback.vue`

**Interfaces:**
- `ScreenPanel`：props `title: string`、`hint?: string`，插槽 `default` 与 `extra`。
- `ScreenChart`：props `option: EChartsOption`、`pixelRatio: number`、`empty?: boolean`、`emptyText?: string`。
- `SourceShare`：props `items: ScreenSourceAgg[]`。
- `ScreenMap`：props `items: ScreenProvince[]`、`pixelRatio: number`、`reduceMotion: boolean`。

- [ ] **Step 1: 创建统一面板**

```vue
<template>
  <section class="screen-panel">
    <header class="panel-head">
      <div class="panel-heading">
        <span class="panel-mark"></span>
        <h2>{{ title }}</h2>
        <span v-if="hint" class="panel-hint">{{ hint }}</span>
      </div>
      <div class="panel-extra"><slot name="extra"></slot></div>
    </header>
    <div class="panel-body"><slot></slot></div>
  </section>
</template>

<script setup lang="ts">
defineProps<{ title: string; hint?: string }>();
</script>

<style scoped>
.screen-panel {
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: linear-gradient(180deg, rgba(16, 27, 24, 0.96), rgba(11, 20, 18, 0.96));
  border: 1px solid rgba(151, 224, 203, 0.14);
  border-radius: 4px;
  box-shadow: inset 0 1px 0 rgba(237, 244, 239, 0.025);
  overflow: hidden;
}
.panel-head {
  height: 42px;
  flex: 0 0 42px;
  padding: 0 14px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid rgba(151, 224, 203, 0.08);
}
.panel-heading { display: flex; align-items: center; gap: 9px; min-width: 0; }
.panel-mark { width: 3px; height: 14px; background: #87e8d0; box-shadow: 0 0 10px rgba(135, 232, 208, 0.45); }
.panel-heading h2 { margin: 0; font-size: 16px; font-weight: 600; letter-spacing: 1px; color: #edf4ef; }
.panel-hint { color: #6f857b; font-size: 11px; white-space: nowrap; }
.panel-extra { display: flex; align-items: center; gap: 8px; color: #93a79e; font-size: 12px; }
.panel-body { flex: 1; min-height: 0; padding: 10px 12px 12px; box-sizing: border-box; }
</style>
```

- [ ] **Step 2: 创建可重建的 ECharts 组件**

```vue
<template>
  <div class="chart-shell">
    <div ref="chartRef" class="chart-canvas"></div>
    <div v-if="empty" class="chart-empty">{{ emptyText }}</div>
  </div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue';
import * as echarts from 'echarts';

const props = withDefaults(defineProps<{
  option: echarts.EChartsOption;
  pixelRatio: number;
  empty?: boolean;
  emptyText?: string;
}>(), {
  empty: false,
  emptyText: '暂无数据'
});

const chartRef = ref<HTMLDivElement>();
let chart: echarts.ECharts | null = null;
let observer: ResizeObserver | null = null;

function rebuild() {
  chart?.dispose();
  chart = null;
  if (!chartRef.value) return;
  chart = echarts.init(chartRef.value, undefined, { devicePixelRatio: props.pixelRatio });
  chart.setOption(props.option);
}

onMounted(() => {
  rebuild();
  if (typeof ResizeObserver !== 'undefined' && chartRef.value) {
    observer = new ResizeObserver(() => chart?.resize());
    observer.observe(chartRef.value);
  }
});

watch(() => props.option, (option) => {
  chart?.setOption(option, { notMerge: true });
}, { deep: true });

watch(() => props.pixelRatio, rebuild);

onBeforeUnmount(() => {
  observer?.disconnect();
  chart?.dispose();
  chart = null;
});
</script>

<style scoped>
.chart-shell { position: relative; width: 100%; height: 100%; min-height: 0; }
.chart-canvas { width: 100%; height: 100%; }
.chart-empty {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  color: #6f857b;
  font-size: 13px;
  pointer-events: none;
}
</style>
```

- [ ] **Step 3: 创建来源占比条**

```vue
<template>
  <div class="source-share">
    <div class="share-bar" aria-label="今日来源净销量占比">
      <span
        v-for="item in items"
        :key="item.channel"
        :style="{ width: percents[item.channel] + '%', background: colors[item.channel] }"
      ></span>
    </div>
    <div class="share-legend">
      <div v-for="item in items" :key="item.channel" class="legend-item">
        <i :style="{ background: colors[item.channel] }"></i>
        <span>{{ channelLabel(item.channel) }}</span>
        <strong>{{ item.netQty }}</strong>
        <em>{{ percents[item.channel] }}%</em>
      </div>
    </div>
    <div v-if="!hasPositive" class="share-empty">今日暂无可比较的正净销量，实际值仍在上方显示</div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import type { ScreenSourceAgg } from '@/api/fawrs/screen';
import { channelLabel, sourceSharePercents } from '../screenUtils';

const props = defineProps<{ items: ScreenSourceAgg[] }>();
const colors: Record<string, string> = {
  STORE: '#87E8D0',
  WAREHOUSE: '#E8C468',
  MALL: '#FF7B72'
};
const percents = computed(() => sourceSharePercents(props.items));
const hasPositive = computed(() => props.items.some((item) => Number(item.netQty) > 0));
</script>

<style scoped>
.source-share { height: 100%; display: flex; flex-direction: column; justify-content: center; gap: 16px; }
.share-bar { display: flex; height: 10px; gap: 3px; background: rgba(151, 224, 203, 0.06); overflow: hidden; }
.share-bar span { height: 100%; transition: width 0.45s ease; }
.share-legend { display: grid; grid-template-columns: repeat(3, 1fr); gap: 12px; }
.legend-item { display: grid; grid-template-columns: 8px 1fr auto auto; align-items: center; gap: 7px; font-size: 13px; color: #93a79e; }
.legend-item i { width: 7px; height: 7px; border-radius: 50%; }
.legend-item strong { color: #edf4ef; font-family: 'Bahnschrift', 'DIN Alternate', 'Roboto Mono', monospace; font-size: 20px; }
.legend-item em { color: #6f857b; font-style: normal; font-size: 12px; }
.share-empty { color: #6f857b; font-size: 12px; }
@media (prefers-reduced-motion: reduce) { .share-bar span { transition: none; } }
</style>
```

- [ ] **Step 4: 创建地图和失败降级**

```vue
<template>
  <div class="map-wrap">
    <ScreenMapFallback v-if="mapFailed" :items="items" />
    <div v-else-if="!mapReady" class="map-loading">地图资源加载中，销售统计不受影响</div>
    <ScreenChart v-else :option="mapOption" :pixel-ratio="pixelRatio" :empty="!items.length" empty-text="今日暂无省级销售" />
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import * as echarts from 'echarts';
import type { ScreenProvince } from '@/api/fawrs/screen';
import ScreenChart from './ScreenChart.vue';
import ScreenMapFallback from './ScreenMapFallback.vue';

const props = defineProps<{
  items: ScreenProvince[];
  pixelRatio: number;
  reduceMotion: boolean;
}>();

const MAP_URL = 'https://geo.datav.aliyun.com/areas_v3/bound/100000_full.json';
const mapReady = ref(false);
const mapFailed = ref(false);
let controller: AbortController | null = null;

const mapOption = computed<echarts.EChartsOption>(() => {
  const max = Math.max(1, ...props.items.map((item) => Number(item.value) || 0));
  return {
    animation: !props.reduceMotion,
    tooltip: {
      trigger: 'item',
      formatter: (params: any) => `${params.name}<br/>净件数：${Number(params.value || 0)}`
    },
    visualMap: {
      min: 0,
      max,
      left: 12,
      bottom: 12,
      text: ['高', '低'],
      textStyle: { color: '#93A79E' },
      inRange: { color: ['#10251F', '#1E5D4D', '#4EA88F', '#87E8D0'] },
      calculable: true
    },
    series: [{
      type: 'map',
      map: 'china',
      roam: false,
      zoom: 1.08,
      label: { show: false },
      itemStyle: { areaColor: '#10251F', borderColor: 'rgba(135, 232, 208, 0.42)' },
      emphasis: {
        label: { show: true, color: '#EDF4EF' },
        itemStyle: { areaColor: '#2C7C67' }
      },
      data: props.items
    }]
  };
});

onMounted(async () => {
  controller = new AbortController();
  try {
    const response = await fetch(MAP_URL, { signal: controller.signal });
    if (!response.ok) throw new Error(`map ${response.status}`);
    const geoJson = await response.json();
    echarts.registerMap('china', geoJson as any);
    mapReady.value = true;
  } catch (error) {
    if ((error as Error).name !== 'AbortError') mapFailed.value = true;
  }
});

onBeforeUnmount(() => controller?.abort());
</script>

<style scoped>
.map-wrap { height: 100%; min-height: 0; }
.map-loading { height: 100%; display: grid; place-items: center; color: #6f857b; font-size: 13px; }
</style>
```

再创建 `ScreenMapFallback.vue`，避免地图失败时出现空白：

```vue
<template>
  <div class="map-fallback">
    <div v-for="item in items" :key="item.name" class="province-line">
      <span class="province-name">{{ item.name }}</span>
      <span class="province-track"><i :style="{ width: width(item.value) }"></i></span>
      <strong>{{ item.value }}</strong>
    </div>
    <div v-if="!items.length" class="province-empty">今日暂无省级销售数据</div>
  </div>
</template>

<script setup lang="ts">
import type { ScreenProvince } from '@/api/fawrs/screen';
const props = defineProps<{ items: ScreenProvince[] }>();
function width(value: number): string {
  const max = Math.max(1, ...props.items.map((item) => Number(item.value) || 0));
  return `${Math.max(2, Math.round((Number(value) / max) * 100))}%`;
}
</script>

<style scoped>
.map-fallback { height: 100%; overflow: hidden; padding: 8px 10px; box-sizing: border-box; }
.province-line { display: grid; grid-template-columns: 86px 1fr 42px; align-items: center; gap: 10px; padding: 8px 0; font-size: 13px; }
.province-name { color: #93a79e; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.province-track { height: 8px; background: rgba(151, 224, 203, 0.07); }
.province-track i { display: block; height: 100%; background: #87e8d0; }
.province-line strong { color: #edf4ef; text-align: right; font-family: 'Roboto Mono', monospace; }
.province-empty { padding-top: 80px; text-align: center; color: #6f857b; }
</style>
```

- [ ] **Step 5: 运行 Admin 构建验证组件**

```bash
export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
cd admin
npx vue-tsc --noEmit
npm run build:prod
```

Expected: 类型检查和生产构建成功；此时旧 `index.vue` 尚未引用新组件，新增组件仍会被 `vue-tsc` 检查。

- [ ] **Step 6: 提交**

```bash
git add admin/src/views/fawrs/screen/components
git commit -m "feat: 新增指挥舱图表与地图组件"
```

---

### Task 5: 实时事件流与指挥舱主页面

**Files:**
- Create: `admin/src/views/fawrs/screen/components/EventStream.vue`
- Modify: `admin/src/views/fawrs/screen/index.vue`

**Interfaces:**
- `EventStream` props `events: ScreenEvent[]`、`flashKey: string`；emit `pause-change(boolean)`。
- 主页面调用 `getScreenStats(channel)` 与 `getScreenEvents({ channel, limit: 40, direction: 'ALL' })`。
- 统计每 5 秒刷新，事件每 8 秒刷新；页面隐藏暂停，重新可见立即刷新；事件列表悬停时跳过事件刷新。
- 页面保留 `/fawrs/screen` 隐藏全屏路由，不新增菜单。

- [ ] **Step 1: 创建事件流组件**

```vue
<template>
  <div
    class="event-stream"
    @mouseenter="$emit('pause-change', true)"
    @mouseleave="$emit('pause-change', false)"
  >
    <div class="event-tabs" role="tablist" aria-label="事件方向筛选">
      <button
        v-for="tab in tabs"
        :key="tab.value"
        type="button"
        :class="{ active: direction === tab.value }"
        @click="direction = tab.value"
      >{{ tab.label }}</button>
    </div>
    <div class="event-list">
      <article
        v-for="event in visibleEvents"
        :key="event.eventKey"
        class="event-row"
        :class="{ flash: event.eventKey === flashKey }"
      >
        <div class="event-line">
          <span class="event-type" :style="{ color: EVENT_COLORS[event.eventType] || '#93A79E' }">
            {{ eventTypeLabel(event.eventType) }}
          </span>
          <time>{{ timeText(event.createTime) }}</time>
        </div>
        <div class="event-org" :title="orgText(event)">{{ orgText(event) }}</div>
        <div class="event-product" :title="event.productSummary || ''">
          {{ event.productSummary || '未记录商品摘要' }}
        </div>
        <div class="event-foot">
          <span class="event-order" :title="orderText(event)">{{ orderText(event) }}</span>
          <strong :style="{ color: EVENT_COLORS[event.eventType] || '#EDF4EF' }">
            {{ formatEventQty(event.qty, event.direction) }}
          </strong>
          <span v-if="event.totalAmount !== null" class="event-amount">¥{{ formatAmount(event.totalAmount) }}</span>
        </div>
      </article>
      <div v-if="!visibleEvents.length" class="event-empty">
        {{ direction === 'ALL' ? '暂无业务事件' : `暂无${activeLabel}事件` }}
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import type { ScreenDirection, ScreenEvent } from '@/api/fawrs/screen';
import { EVENT_COLORS, eventTypeLabel, filterEvents, formatAmount, formatEventQty } from '../screenUtils';

const props = defineProps<{ events: ScreenEvent[]; flashKey: string }>();
defineEmits<{ (event: 'pause-change', value: boolean): void }>();

const tabs: { value: ScreenDirection; label: string }[] = [
  { value: 'ALL', label: '全部' },
  { value: 'SALE', label: '销售' },
  { value: 'RETURN', label: '退货' },
  { value: 'IMPORT', label: '导入' }
];
const direction = ref<ScreenDirection>('ALL');
const visibleEvents = computed(() => filterEvents(props.events, direction.value));
const activeLabel = computed(() => tabs.find((tab) => tab.value === direction.value)?.label || '');

function timeText(value: string): string {
  return value ? value.slice(11, 19) : '--:--:--';
}

function orgText(event: ScreenEvent): string {
  const warehouse = event.warehouseName ? ` · ${event.warehouseName}` : '';
  const operator = event.operatorName ? ` · ${event.operatorName}` : '';
  return `${event.orgName || '未知组织'}${warehouse}${operator}`;
}

function orderText(event: ScreenEvent): string {
  if (event.direction === 'RETURN') {
    return `退货 ${event.returnNo || '-'} / 原单 ${event.orderNo || '-'}`;
  }
  if (event.direction === 'IMPORT') {
    return `外部单 ${event.externalOrderNo || event.orderNo || '-'}`;
  }
  return event.externalOrderNo ? `${event.orderNo || '-'} / ${event.externalOrderNo}` : (event.orderNo || '-');
}
</script>

<style scoped>
.event-stream { height: 100%; min-height: 0; display: flex; flex-direction: column; gap: 8px; }
.event-tabs { display: flex; gap: 4px; flex: 0 0 26px; }
.event-tabs button {
  border: 1px solid transparent;
  background: transparent;
  color: #6f857b;
  padding: 3px 12px;
  font-size: 12px;
  cursor: pointer;
}
.event-tabs button.active { color: #87e8d0; border-color: rgba(135, 232, 208, 0.25); background: rgba(135, 232, 208, 0.07); }
.event-list { flex: 1; min-height: 0; overflow-y: auto; scrollbar-width: thin; scrollbar-color: rgba(135, 232, 208, 0.2) transparent; }
.event-row { padding: 8px 4px 9px; border-bottom: 1px solid rgba(151, 224, 203, 0.08); }
.event-row.flash { animation: event-flash 2.4s ease-out; }
.event-line, .event-foot { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.event-type { font-size: 12px; font-weight: 600; }
.event-line time { color: #61766d; font-size: 11px; font-family: 'Roboto Mono', monospace; }
.event-org { margin-top: 4px; color: #dce8e1; font-size: 13px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.event-product { margin-top: 2px; color: #7f958b; font-size: 11px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.event-foot { margin-top: 5px; }
.event-order { flex: 1; min-width: 0; color: #61766d; font-size: 10px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.event-foot strong { font-size: 15px; font-family: 'Bahnschrift', 'Roboto Mono', monospace; }
.event-amount { min-width: 66px; text-align: right; color: #93a79e; font-size: 11px; font-family: 'Roboto Mono', monospace; }
.event-empty { padding-top: 70px; text-align: center; color: #61766d; font-size: 13px; }
@keyframes event-flash { 0% { background: rgba(135, 232, 208, 0.18); } 100% { background: transparent; } }
@media (prefers-reduced-motion: reduce) { .event-row.flash { animation: none; } }
</style>
```

- [ ] **Step 2: 用以下脚本替换 index.vue 的 `<script setup>`**

保留单文件组件结构，脚本必须使用这些确切变量和方法，模板在 Step 3 给出：

```typescript
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import * as echarts from 'echarts';
import {
  getScreenEvents,
  getScreenStats,
  type ScreenChannel,
  type ScreenEvent,
  type ScreenStats
} from '@/api/fawrs/screen';
import ScreenPanel from './components/ScreenPanel.vue';
import ScreenChart from './components/ScreenChart.vue';
import ScreenMap from './components/ScreenMap.vue';
import SourceShare from './components/SourceShare.vue';
import EventStream from './components/EventStream.vue';
import {
  CHANNEL_OPTIONS,
  channelLabel,
  chartPixelRatio,
  formatAmount,
  stageScale
} from './screenUtils';

const title = import.meta.env.VITE_APP_TITLE;
function emptyStats(): ScreenStats {
  return {
    channel: 'ALL',
    today: { orderCount: 0, netQty: 0, totalAmount: '0.00' },
    total: { orderCount: 0, netQty: 0, totalAmount: '0.00' },
    storeCount: 0,
    warehouseCount: 0,
    provinceAgg: [],
    storeTop: [],
    productTop: [],
    recentOrders: [],
    trend7d: [],
    sourceAgg: [
      { channel: 'STORE', orderCount: 0, netQty: 0, totalAmount: '0.00' },
      { channel: 'WAREHOUSE', orderCount: 0, netQty: 0, totalAmount: '0.00' },
      { channel: 'MALL', orderCount: 0, netQty: 0, totalAmount: '0.00' }
    ]
  };
}

const stats = ref<ScreenStats>(emptyStats());
const events = ref<ScreenEvent[]>([]);
const channel = ref<ScreenChannel>('ALL');
const centerMode = ref<'MAP' | 'PRODUCT'>('MAP');
const nowText = ref('');
const lastUpdated = ref('--:--:--');
const errorText = ref('');
const scale = ref(1);
const pixelRatio = ref(1);
const reduceMotion = ref(false);
const isFullscreen = ref(false);
const flashKey = ref('');
const eventsPaused = ref(false);
const loadingStats = ref(false);
const loadingEvents = ref(false);

let clockTimer: ReturnType<typeof setInterval> | null = null;
let statsTimer: ReturnType<typeof setInterval> | null = null;
let eventTimer: ReturnType<typeof setInterval> | null = null;
let flashTimer: ReturnType<typeof setTimeout> | null = null;

const stageStyle = computed(() => ({
  transform: `translate(-50%, -50%) scale(${scale.value})`
}));
const sourceItems = computed(() => stats.value.sourceAgg?.length
  ? stats.value.sourceAgg
  : emptyStats().sourceAgg);
const channelHint = computed(() => channelLabel(channel.value));

const AXIS_COLOR = '#7F958B';
const SPLIT_COLOR = 'rgba(151, 224, 203, 0.09)';

function horizontalBarOption(
  rows: { name: string; value: number; color?: string }[],
  defaultColor: string
): echarts.EChartsOption {
  return {
    animation: !reduceMotion.value,
    grid: { left: 6, right: 34, top: 8, bottom: 8, containLabel: true },
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    xAxis: {
      type: 'value',
      minInterval: 1,
      axisLabel: { color: AXIS_COLOR, fontSize: 11 },
      splitLine: { lineStyle: { color: SPLIT_COLOR } },
      axisLine: { show: false },
      axisTick: { show: false }
    },
    yAxis: {
      type: 'category',
      inverse: true,
      data: rows.map((row) => row.name),
      axisLabel: { color: '#B8C8C0', fontSize: 12, width: 118, overflow: 'truncate' },
      axisLine: { show: false },
      axisTick: { show: false }
    },
    series: [{
      type: 'bar',
      barWidth: 11,
      data: rows.map((row) => ({
        value: row.value,
        itemStyle: { color: row.color || defaultColor, borderRadius: [0, 3, 3, 0] }
      })),
      label: { show: true, position: 'right', color: '#DCE8E1', fontSize: 11 }
    }]
  };
}

const trendOption = computed<echarts.EChartsOption>(() => ({
  animation: !reduceMotion.value,
  grid: { left: 12, right: 16, top: 28, bottom: 10, containLabel: true },
  tooltip: {
    trigger: 'axis',
    formatter: (params: any) => {
      const index = params[0]?.dataIndex ?? 0;
      const row = stats.value.trend7d[index];
      return `${row?.bizDate || ''}<br/>净件数：${row?.netQty ?? 0}<br/>销售额：¥${formatAmount(row?.totalAmount)}<br/>单数：${row?.orderCount ?? 0}`;
    }
  },
  xAxis: {
    type: 'category',
    data: stats.value.trend7d.map((row) => row.bizDate.slice(5)),
    axisLabel: { color: AXIS_COLOR, fontSize: 11 },
    axisLine: { lineStyle: { color: SPLIT_COLOR } },
    axisTick: { show: false }
  },
  yAxis: {
    type: 'value',
    minInterval: 1,
    axisLabel: { color: AXIS_COLOR, fontSize: 11 },
    splitLine: { lineStyle: { color: SPLIT_COLOR } }
  },
  series: [{
    type: 'bar',
    barWidth: 18,
    data: stats.value.trend7d.map((row) => row.netQty),
    itemStyle: { color: '#87E8D0', borderRadius: [3, 3, 0, 0] },
    emphasis: { itemStyle: { color: '#B7F5E5' } }
  }]
}));

const orgOption = computed(() => horizontalBarOption(stats.value.storeTop.map((item) => ({
  name: item.storeName,
  value: Number(item.netQty),
  color: item.channel === 'WAREHOUSE' ? '#E8C468' : item.channel === 'MALL' ? '#FF7B72' : '#87E8D0'
})), '#87E8D0'));

const productOption = computed(() => horizontalBarOption(stats.value.productTop.map((item) => ({
  name: item.productName,
  value: Number(item.netQty)
})), '#87E8D0'));

const centerProductOption = computed(() => horizontalBarOption(stats.value.productTop.map((item) => ({
  name: `${item.productName} / ${item.productCode}`,
  value: Number(item.netQty)
})), '#6EA8FE'));

async function loadStats() {
  if (loadingStats.value || document.hidden) return;
  loadingStats.value = true;
  try {
    const { data } = await getScreenStats(channel.value);
    stats.value = data;
    errorText.value = '';
    lastUpdated.value = new Date().toLocaleTimeString('zh-CN', { hour12: false });
  } catch (error) {
    errorText.value = '统计刷新失败，已保留上次数据';
  } finally {
    loadingStats.value = false;
  }
}

async function loadEvents() {
  if (loadingEvents.value || eventsPaused.value || document.hidden) return;
  loadingEvents.value = true;
  try {
    const { data } = await getScreenEvents({ channel: channel.value, limit: 40, direction: 'ALL' });
    const previousKeys = new Set(events.value.map((event) => event.eventKey));
    const newestSale = previousKeys.size
      ? data.find((event) => event.direction === 'SALE' && !previousKeys.has(event.eventKey))
      : undefined;
    if (newestSale) {
      flashKey.value = newestSale.eventKey;
      if (flashTimer) clearTimeout(flashTimer);
      flashTimer = setTimeout(() => { flashKey.value = ''; }, 2500);
    }
    events.value = data;
  } catch (error) {
    errorText.value = '事件刷新失败，已保留上次列表';
  } finally {
    loadingEvents.value = false;
  }
}

function changeChannel(value: ScreenChannel) {
  if (channel.value === value) return;
  channel.value = value;
  events.value = [];
  loadStats();
  loadEvents();
}

function refreshAll() {
  loadStats();
  loadEvents();
}

function onEventPauseChange(paused: boolean) {
  eventsPaused.value = paused;
  if (!paused) loadEvents();
}

function updateClock() {
  const now = new Date();
  const pad = (value: number) => String(value).padStart(2, '0');
  nowText.value = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())} ${pad(now.getHours())}:${pad(now.getMinutes())}:${pad(now.getSeconds())}`;
}

function updateViewport() {
  scale.value = stageScale(window.innerWidth, window.innerHeight);
  const nextRatio = chartPixelRatio(window.devicePixelRatio || 1, scale.value);
  if (Math.abs(nextRatio - pixelRatio.value) >= 0.2 || nextRatio === 2) {
    pixelRatio.value = nextRatio;
  }
}

async function toggleFullscreen() {
  if (document.fullscreenElement) {
    await document.exitFullscreen();
  } else {
    await document.documentElement.requestFullscreen();
  }
}

function onVisibilityChange() {
  if (!document.hidden) refreshAll();
}

function onFullscreenChange() {
  isFullscreen.value = Boolean(document.fullscreenElement);
}

onMounted(() => {
  reduceMotion.value = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  updateViewport();
  updateClock();
  clockTimer = setInterval(updateClock, 1000);
  window.addEventListener('resize', updateViewport);
  document.addEventListener('visibilitychange', onVisibilityChange);
  document.addEventListener('fullscreenchange', onFullscreenChange);
  refreshAll();
  statsTimer = setInterval(loadStats, 5000);
  eventTimer = setInterval(loadEvents, 8000);
});

onBeforeUnmount(() => {
  if (clockTimer) clearInterval(clockTimer);
  if (statsTimer) clearInterval(statsTimer);
  if (eventTimer) clearInterval(eventTimer);
  if (flashTimer) clearTimeout(flashTimer);
  window.removeEventListener('resize', updateViewport);
  document.removeEventListener('visibilitychange', onVisibilityChange);
  document.removeEventListener('fullscreenchange', onFullscreenChange);
});
```

- [ ] **Step 3: 替换 index.vue 的 template**

```vue
<template>
  <div class="screen-wrap">
    <div class="screen-stage" :style="stageStyle">
      <header class="screen-header">
        <div class="header-meta">
          <span>{{ nowText }}</span>
          <span>门店 {{ stats.storeCount }} · 仓库 {{ stats.warehouseCount }}</span>
        </div>
        <div class="header-title">
          <span class="title-line"></span>
          <h1>{{ title }}经营指挥舱</h1>
          <span class="title-line"></span>
        </div>
        <div class="header-actions">
          <div class="channel-switch">
            <button
              v-for="option in CHANNEL_OPTIONS"
              :key="option.value"
              type="button"
              :class="{ active: channel === option.value }"
              @click="changeChannel(option.value)"
            >{{ option.label }}</button>
          </div>
          <button type="button" class="icon-button" title="立即刷新" @click="refreshAll">刷新</button>
          <button type="button" class="icon-button" :title="isFullscreen ? '退出全屏' : '进入全屏'" @click="toggleFullscreen">
            {{ isFullscreen ? '退出' : '全屏' }}
          </button>
        </div>
      </header>

      <section class="kpi-row">
        <article class="kpi-card">
          <span class="kpi-index">01</span>
          <div><p>今日净件数</p><strong>{{ stats.today.netQty }}</strong><em>退货已回写原销售单</em></div>
        </article>
        <article class="kpi-card">
          <span class="kpi-index">02</span>
          <div><p>今日销售额</p><strong>¥{{ formatAmount(stats.today.totalAmount) }}</strong><em>吊牌价口径</em></div>
        </article>
        <article class="kpi-card">
          <span class="kpi-index">03</span>
          <div><p>今日销售单数</p><strong>{{ stats.today.orderCount }}</strong><em>{{ channelHint }}</em></div>
        </article>
        <article class="kpi-card">
          <span class="kpi-index">04</span>
          <div><p>累计净销量</p><strong>{{ stats.total.netQty }}</strong><em>累计销售额 ¥{{ formatAmount(stats.total.totalAmount) }} · {{ stats.total.orderCount }} 单</em></div>
        </article>
      </section>

      <div v-if="errorText" class="screen-error" role="status">{{ errorText }}</div>
      <div v-else class="screen-updated">
        {{ loadingStats || loadingEvents ? '正在刷新…' : `更新于 ${lastUpdated}` }}
      </div>

      <main class="screen-body">
        <ScreenPanel title="近 7 日净销量" hint="按销售单日 · 退货回写原单" class="trend-panel">
          <ScreenChart :option="trendOption" :pixel-ratio="pixelRatio" :empty="!stats.trend7d.some((row) => row.netQty)" />
        </ScreenPanel>

        <ScreenPanel title="组织 TOP5" hint="今日净件数" class="org-panel">
          <ScreenChart :option="orgOption" :pixel-ratio="pixelRatio" :empty="!stats.storeTop.length" />
        </ScreenPanel>

        <ScreenPanel title="全国销售分布" hint="今日净件数" class="map-panel">
          <template #extra>
            <button type="button" class="mini-switch" :class="{ active: centerMode === 'MAP' }" @click="centerMode = 'MAP'">地域</button>
            <button type="button" class="mini-switch" :class="{ active: centerMode === 'PRODUCT' }" @click="centerMode = 'PRODUCT'">商品</button>
          </template>
          <ScreenMap v-if="centerMode === 'MAP'" :items="stats.provinceAgg" :pixel-ratio="pixelRatio" :reduce-motion="reduceMotion" />
          <ScreenChart v-else :option="centerProductOption" :pixel-ratio="pixelRatio" :empty="!stats.productTop.length" empty-text="今日暂无商品销售" />
        </ScreenPanel>

        <ScreenPanel title="来源占比" hint="今日净件数" class="source-panel">
          <SourceShare :items="sourceItems" />
        </ScreenPanel>

        <ScreenPanel title="商品 TOP5" hint="今日净件数" class="product-panel">
          <ScreenChart :option="productOption" :pixel-ratio="pixelRatio" :empty="!stats.productTop.length" />
        </ScreenPanel>

        <ScreenPanel title="实时业务事件" hint="销售 / 退货 / 导入" class="event-panel">
          <EventStream :events="events" :flash-key="flashKey" @pause-change="onEventPauseChange" />
        </ScreenPanel>
      </main>
    </div>
  </div>
</template>
```

- [ ] **Step 4: 替换 index.vue 的 style**

样式必须保留以下令牌和网格，不使用外部字体、图片或 Three.js：

```css
.screen-wrap {
  position: fixed;
  inset: 0;
  overflow: hidden;
  background: #08110f;
}
.screen-stage {
  position: absolute;
  left: 50%;
  top: 50%;
  width: 1920px;
  height: 1080px;
  transform-origin: center center;
  box-sizing: border-box;
  padding: 16px 24px 20px;
  display: flex;
  flex-direction: column;
  color: #edf4ef;
  font-family: 'PingFang SC', 'Microsoft YaHei', sans-serif;
  background-color: #08110f;
  background-image:
    linear-gradient(rgba(151, 224, 203, 0.025) 1px, transparent 1px),
    linear-gradient(90deg, rgba(151, 224, 203, 0.025) 1px, transparent 1px),
    radial-gradient(ellipse at 50% 42%, rgba(40, 104, 84, 0.2), transparent 58%);
  background-size: 40px 40px, 40px 40px, 100% 100%;
}
.screen-header { height: 58px; flex: 0 0 58px; display: grid; grid-template-columns: 1fr auto 1fr; align-items: center; border-bottom: 1px solid rgba(151, 224, 203, 0.14); }
.header-meta { display: flex; flex-direction: column; gap: 4px; color: #6f857b; font-size: 12px; font-family: 'Roboto Mono', monospace; }
.header-title { display: flex; align-items: center; gap: 16px; }
.header-title h1 { margin: 0; font-size: 28px; font-weight: 600; letter-spacing: 5px; color: #edf4ef; white-space: nowrap; }
.title-line { width: 54px; height: 1px; background: linear-gradient(90deg, transparent, #87e8d0); }
.title-line:last-child { transform: rotate(180deg); }
.header-actions { justify-self: end; display: flex; align-items: center; gap: 8px; }
.channel-switch { display: flex; border: 1px solid rgba(151, 224, 203, 0.14); }
.channel-switch button { border: 0; background: transparent; color: #93a79e; padding: 7px 11px; font-size: 12px; cursor: pointer; }
.channel-switch button.active { color: #08110f; background: #87e8d0; }
.icon-button { border: 1px solid rgba(151, 224, 203, 0.16); background: transparent; color: #93a79e; padding: 7px 10px; font-size: 12px; cursor: pointer; }
.icon-button:hover, .mini-switch.active { color: #87e8d0; border-color: rgba(135, 232, 208, 0.4); }
.kpi-row { height: 94px; flex: 0 0 94px; display: grid; grid-template-columns: repeat(4, 1fr); gap: 14px; padding-top: 14px; }
.kpi-card { position: relative; display: flex; align-items: center; gap: 16px; padding: 10px 20px; border: 1px solid rgba(151, 224, 203, 0.12); background: rgba(16, 27, 24, 0.8); overflow: hidden; }
.kpi-card::after { content: ''; position: absolute; right: -24px; bottom: -38px; width: 110px; height: 110px; border: 1px solid rgba(135, 232, 208, 0.08); transform: rotate(45deg); }
.kpi-index { color: #36584c; font-size: 12px; font-family: 'Roboto Mono', monospace; align-self: flex-start; margin-top: 5px; }
.kpi-card p { margin: 0; color: #93a79e; font-size: 12px; }
.kpi-card strong { display: inline-block; margin-top: 2px; color: #edf4ef; font-size: 30px; line-height: 1.15; font-weight: 600; font-family: 'Bahnschrift', 'DIN Alternate', 'Roboto Mono', monospace; }
.kpi-card em { margin-left: 12px; color: #61766d; font-size: 11px; font-style: normal; }
.screen-error, .screen-updated { height: 22px; flex: 0 0 22px; padding-top: 5px; text-align: right; font-size: 11px; color: #61766d; }
.screen-error { color: #e8c468; }
.screen-body { flex: 1; min-height: 0; display: grid; gap: 14px; grid-template-columns: 390px minmax(0, 1fr) 450px; grid-template-rows: minmax(0, 1.55fr) minmax(210px, 0.85fr); }
.trend-panel { grid-column: 1; grid-row: 1; }
.org-panel { grid-column: 1; grid-row: 2; }
.map-panel { grid-column: 2; grid-row: 1; }
.source-panel { grid-column: 2; grid-row: 2; }
.product-panel { grid-column: 3; grid-row: 1; }
.event-panel { grid-column: 3; grid-row: 2; }
.mini-switch { border: 0; background: transparent; color: #6f857b; font-size: 11px; cursor: pointer; padding: 3px 6px; }
.mini-switch.active { color: #87e8d0; }
@media (prefers-reduced-motion: reduce) {
  .screen-stage *, .screen-stage *::before, .screen-stage *::after { animation-duration: 0.01ms !important; transition-duration: 0.01ms !important; }
}
```

- [ ] **Step 5: 运行工具测试、类型检查和生产构建**

```bash
export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
cd admin
npx vitest run src/views/fawrs/screen/screenUtils.test.ts
npx vue-tsc --noEmit
npm run build:prod
```

Expected: 5 个工具测试通过，类型检查和生产构建成功。

- [ ] **Step 6: 本地浏览器验收布局**

启动本地后端和 Admin 开发服务，使用有权限的企业账号进入 `/fawrs/screen`。分别设置浏览器视口为 `1920×1080` 与 `3840×2160`，检查：

- 页面无外层滚动条，六个面板不重叠，长订单号和长商品名显示省略号。
- 切换 `ALL/STORE/WAREHOUSE/MALL` 后统计和事件同时刷新。
- 事件方向页签只过滤当前事件列表，空列表显示具体提示。
- 断开地图域名后，地图区域变成省份条形排行，其他图表仍正常。
- 页面切到后台后网络轮询停止，重新可见立即刷新；鼠标停在事件列表时事件请求暂停。

若没有可用的本地业务数据，可用浏览器网络拦截返回 `ScreenStats` 与 `ScreenEvent[]` 的固定夹具，但不得把夹具检查记录成真实接口联调。

- [ ] **Step 7: 提交**

```bash
git add admin/src/views/fawrs/screen
git commit -m "feat: 上线经营指挥舱单屏界面"
```

---

### Task 6: 全量验证、V44 部署说明与发布包

**Files:**
- Create: `deploy/V44-DEPLOY.md`
- Modify: `docs/superpowers/plans/2026-12-30-v44-screen-command-center.md`，勾选已实际完成的步骤并追加验证记录
- Create ignored release artifacts under: `deploy/out/fawrs-v44-20261230/`

**Interfaces:**
- 发布包根目录包含 `ruoyi-admin.jar`、`admin-dist/`、`server-update.sh`、`V44-DEPLOY.md`。
- 发布包不包含 H5、小程序、SQL、`.env` 或生产凭证。

- [ ] **Step 1: 运行后端全量测试**

```bash
cd server
mvn -pl ruoyi-modules/fawrs-business \
  -DskipTests=false -Dmaven.test.skip=false test
```

Expected: `BUILD SUCCESS`，`Failures: 0, Errors: 0`。记录实际测试总数；不得沿用 V43 的 296 作为 V44 结果。

- [ ] **Step 2: 运行 Admin 全部单元测试与生产构建**

```bash
export PATH="$HOME/.nvm/versions/node/v22.22.2/bin:$PATH"
cd admin
npx vitest run
npm run build:prod
```

Expected: 全部测试通过，`dist/index.html` 与 `dist/assets/` 正常生成。

- [ ] **Step 3: 打包后端**

```bash
cd server
mvn -pl ruoyi-admin -am -DskipTests package
ls -lh ruoyi-admin/target/ruoyi-admin.jar
```

Expected: `BUILD SUCCESS` 且 jar 存在。该命令跳过测试仅用于打包，不替代 Step 1。

- [ ] **Step 4: 写部署说明**

创建 `deploy/V44-DEPLOY.md`，内容必须包含以下操作和边界：

```markdown
# V44 经营指挥舱部署说明

V44 升级销售大屏和统一事件流，不包含数据库迁移、菜单权限、环境变量或 Nginx 变更。

## 更新内容

- 默认展示全部来源，可切换门店、企业仓库和商城履约。
- 新增近 7 日趋势、来源占比、仓库数量、组织类型、商品 TOP 和实时事件流。
- 事件区分门店上报、仓库发货、商城上报、门店/仓库/商城退货和商城订单导入。
- 商城导入只进入事件流，不进入销售 KPI；退货不再次扣减 KPI。
- 适配 1920×1080、2K 和 4K，地图加载失败时显示省份条形排行。

## 部署步骤

将 `fawrs-v44-20261230.tar.gz` 上传到服务器 `/tmp`，执行：

```bash
cd /tmp
tar -xzf fawrs-v44-20261230.tar.gz
cd fawrs-v44-20261230
bash server-update.sh "$PWD"
```

脚本自动备份旧 jar 和 Admin 到 `/opt/fawrs/backups/<时间戳>`，替换后端和 Admin，重启并检查 `http://127.0.0.1:8081/`。本包没有 `app-h5`，脚本会跳过 H5；不会修改 `/opt/fawrs/.env`，也不会执行 SQL。

部署后强制刷新 Admin，进入原菜单或直接访问 `/fawrs/screen`。H5、顾客领奖页和微信小程序不需要重新发布。

## 验证

1. 平台或企业账号进入指挥舱，确认顶部显示门店数和仓库数。
2. 依次切换全部、门店、仓库、商城，检查 KPI、趋势、TOP、地图和事件均刷新。
3. 用一笔测试销售确认出现对应 `*_REPORT` 事件；做一笔测试退货确认出现负数 `*_RETURN` 事件，且今日净件数只按原销售单 `returned_qty` 减少一次。
4. 导入一笔商城订单但不发货，确认出现“商城导入”且销售 KPI 不变；仓库发货后出现“商城上报”并进入 KPI。
5. 检查事件方向筛选、悬停暂停、页面隐藏后恢复、手动刷新和全屏。
6. 在 1920×1080 与 3840×2160 下检查无外层滚动条、面板不重叠、长文本省略；阻断地图域名后确认省份条形降级可用。

## 回滚

从脚本输出的备份目录恢复 `ruoyi-admin.jar` 和 `admin-dist`，重启 `fawrs-server`。V44 没有数据库结构变化，不需要执行回滚 SQL。
```

- [ ] **Step 5: 生成发布目录和 tar 包**

```bash
cd /Users/mac/dev/FA-WSRS
PKG=deploy/out/fawrs-v44-20261230
mkdir -p "$PKG/admin-dist"
cp server/ruoyi-admin/target/ruoyi-admin.jar "$PKG/ruoyi-admin.jar"
cp -a admin/dist/. "$PKG/admin-dist/"
cp deploy/server-update.sh "$PKG/server-update.sh"
cp deploy/V44-DEPLOY.md "$PKG/V44-DEPLOY.md"
tar -C deploy/out -czf deploy/out/fawrs-v44-20261230.tar.gz fawrs-v44-20261230
shasum -a 256 deploy/out/fawrs-v44-20261230.tar.gz
ls -lh deploy/out/fawrs-v44-20261230.tar.gz
```

Expected: 生成单个 tar.gz 和 SHA-256。包内不得出现 `app-h5`、`mp-weixin`、`.env`、SQL 或 PDF。

- [ ] **Step 6: 检查工作区并提交文档**

```bash
git status --short
git diff --check
git add deploy/V44-DEPLOY.md docs/superpowers/plans/2026-12-30-v44-screen-command-center.md
git commit -m "docs: 补充V44经营指挥舱部署说明"
git push origin main
```

Expected: 只提交 V44 相关代码和文档；`docs/贝来米支付接口文档-261209.pdf` 保持未跟踪，不加入提交。

- [ ] **Step 7: 记录真实验证结果**

在计划末尾追加：

```markdown
## 验证记录

- 后端：`fawrs-business` 全量 **315** 项测试通过，`Failures: 0, Errors: 0, Skipped: 0`，Maven `BUILD SUCCESS`。
- Admin：Vitest **13 个文件 / 53 个用例**全部通过；`npm run build:prod` 退出码 `0`。`vue-tsc --noEmit` 仍有其他模块既有 **55** 条错误，`screen.ts`、`screenUtils.ts` 和大屏组件均无诊断。
- 后端打包：`ruoyi-admin.jar` **150,318,726 字节**，`mvn -pl ruoyi-admin -am -DskipTests package` 为 `BUILD SUCCESS`。
- 浏览器：使用临时预览页和固定夹具验证，未连接真实业务接口。已验证 `1920×1080` 与 `3840×2160` 无外层滚动、面板无越界；事件“退货”筛出 6 条、“导入”筛出 3 条；悬停时事件请求数保持 `1 → 1`，移出后变为 `2`；模拟页面隐藏时统计请求数保持 `9 → 9`，恢复可见后变为 `10`；全屏进入成功；阻断地图 GeoJSON 后显示 8 行省份降级排行。另复现并修复渠道切换竞态：延迟的旧渠道响应不再覆盖新渠道，切换后立即发起当前渠道请求。
- 真实接口联调、真实微信/支付链路和生产浏览器验证：**未执行**。
- 发布包：`deploy/out/fawrs-v44-20261230.tar.gz`，**139,388,250 字节**；SHA-256 `6d763a03752646206e50af470eae71e17ff5b32a1c7ef4391576fe6f0b4f09f4`。`gzip -t`、tar 完整性检查和 `server-update.sh` 语法检查通过；包内无 SQL、H5、小程序、`.env` 或 PDF。
- 生产部署：未执行；由用户在测试环境确认后按 `deploy/V44-DEPLOY.md` 操作。
```

记录后单独提交并推送：

```bash
git add docs/superpowers/plans/2026-12-30-v44-screen-command-center.md
git commit -m "docs: 记录V44验证结果"
git push origin main
```
