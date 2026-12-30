package org.dromara.fawrs.screen;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.redis.utils.RedisUtils;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.mapper.SaleOrderItemMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.dromara.common.core.utils.StringUtils;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 批发商销售大屏（租户内实时聚合；净件数 = total_qty - returned_qty，作废单除外）
 */
@Service
@RequiredArgsConstructor
public class ScreenService {

    private static final String CACHE_KEY = "fawrs:screen:stats:";
    private static final Duration CACHE_TTL = Duration.ofSeconds(5);
    private static final int TOP_SIZE = 5;
    private static final int RECENT_SIZE = 10;

    private final SaleOrderMapper saleOrderMapper;
    private final SaleOrderItemMapper saleOrderItemMapper;
    private final StoreMapper storeMapper;
    private final UserScopeService userScopeService;

    /**
     * 大屏聚合（5s Redis 缓存；租户拦截器自动限定本租户）
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> stats(String channel) {
        ScreenChannel screenChannel = ScreenChannel.normalize(channel);
        String normalizedChannel = screenChannel.name();
        // 子账号数据范围不同结果不同：缓存键带用户（全量管理员各自 5s 缓存可接受）
        String cacheKey = CACHE_KEY + LoginHelper.getTenantId() + ":" + LoginHelper.getUserId()
            + ":" + normalizedChannel;
        Map<String, Object> cached = RedisUtils.getCacheObject(cacheKey);
        if (cached != null) {
            return cached;
        }
        UserScope scope = userScopeService.current();
        LocalDate today = LocalDate.now();
        Map<Long, Store> storeMap = storeMapper.selectList(new LambdaQueryWrapper<Store>()
                .in(Store::getOrgType, Store.ORG_STORE, Store.ORG_WAREHOUSE))
            .stream()
            .filter(store -> scope.storeVisible(store.getMerchantId(), store.getId()))
            .collect(Collectors.toMap(Store::getId, Function.identity()));

        Map<String, Object> result = new LinkedHashMap<>();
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

        RedisUtils.setCacheObject(cacheKey, result, CACHE_TTL);
        return result;
    }

    /**
     * KPI：单数 / 净件数 / 金额（bizDate 为 null 时统计累计）
     */
    private Map<String, Object> kpi(LocalDate bizDate, UserScope scope, ScreenChannel channel) {
        QueryWrapper<SaleOrder> qw = new QueryWrapper<SaleOrder>()
            .select("COUNT(*) AS orderCount",
                "IFNULL(SUM(total_qty - returned_qty),0) AS netQty",
                "IFNULL(SUM(total_amount),0) AS totalAmount")
            .ne("status", "voided");
        ScreenOrderQuery.applyChannel(qw, channel);
        if (bizDate != null) {
            qw.eq("biz_date", bizDate);
        }
        userScopeService.applyStoreQuery(qw, "merchant_id", "store_id", scope);
        return saleOrderMapper.selectMaps(qw).get(0);
    }

    /**
     * 今日按省净件数（省级销售分布地图用）
     */
    private List<Map<String, Object>> provinceAgg(LocalDate bizDate, Map<Long, Store> storeMap,
                                                  UserScope scope, ScreenChannel channel) {
        Map<String, Long> byProvince = new HashMap<>();
        storeAggRows(bizDate, scope, channel).forEach(row -> {
            Store store = storeMap.get(((Number) row.get("storeId")).longValue());
            String province = store == null || StringUtils.isBlank(store.getProvince()) ? "未知" : store.getProvince();
            byProvince.merge(province, ((Number) row.get("netQty")).longValue(), Long::sum);
        });
        return byProvince.entrySet().stream()
            .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
            .map(entry -> {
                Map<String, Object> item = new HashMap<>();
                item.put("name", entry.getKey());
                item.put("value", entry.getValue());
                return item;
            })
            .toList();
    }

    /**
     * 今日门店销售 TOP（按净件数）
     */
    private List<Map<String, Object>> storeTop(LocalDate bizDate, Map<Long, Store> storeMap,
                                               UserScope scope, ScreenChannel channel) {
        return storeAggRows(bizDate, scope, channel).stream()
            .sorted(Comparator.comparingLong(row -> -((Number) row.get("netQty")).longValue()))
            .limit(TOP_SIZE)
            .map(row -> {
                Store store = storeMap.get(((Number) row.get("storeId")).longValue());
                String rowChannel = String.valueOf(row.get("channel"));
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("storeName", store == null ? "未知门店" : store.getName());
                item.put("orgId", row.get("storeId"));
                item.put("orgType", store == null
                    ? ("WAREHOUSE".equals(rowChannel) ? Store.ORG_WAREHOUSE : Store.ORG_STORE)
                    : store.getOrgType());
                item.put("channel", rowChannel);
                item.put("netQty", row.get("netQty"));
                item.put("amount", row.get("totalAmount"));
                item.put("orderCount", row.get("orderCount"));
                return item;
            })
            .toList();
    }

    private List<Map<String, Object>> storeAggRows(LocalDate bizDate, UserScope scope, ScreenChannel channel) {
        QueryWrapper<SaleOrder> qw = new QueryWrapper<SaleOrder>()
            .select("store_id AS storeId", "business_channel AS channel",
                "COUNT(*) AS orderCount",
                "SUM(total_qty - returned_qty) AS netQty",
                "IFNULL(SUM(total_amount),0) AS totalAmount")
            .eq("biz_date", bizDate)
            .ne("status", "voided")
            .groupBy("store_id", "business_channel");
        ScreenOrderQuery.applyChannel(qw, channel);
        userScopeService.applyStoreQuery(qw, "merchant_id", "store_id", scope);
        return saleOrderMapper.selectMaps(qw);
    }

    /**
     * 今日商品销售 TOP（按净件数；作废单除外）
     */
    private List<Map<String, Object>> productTop(LocalDate bizDate, UserScope scope, ScreenChannel channel) {
        QueryWrapper<SaleOrder> orderWrapper = new QueryWrapper<SaleOrder>()
            .select("id")
            .eq("biz_date", bizDate)
            .ne("status", "voided");
        ScreenOrderQuery.applyChannel(orderWrapper, channel);
        userScopeService.applyStoreQuery(orderWrapper, "merchant_id", "store_id", scope);
        List<Long> orderIds = saleOrderMapper.selectList(orderWrapper)
            .stream().map(SaleOrder::getId).toList();
        if (orderIds.isEmpty()) {
            return List.of();
        }
        List<SaleOrderItem> items = saleOrderItemMapper.selectList(new LambdaQueryWrapper<SaleOrderItem>()
            .in(SaleOrderItem::getOrderId, orderIds));
        Map<String, long[]> qtyByProduct = new HashMap<>();
        Map<String, String> nameByProduct = new HashMap<>();
        for (SaleOrderItem item : items) {
            String code = StringUtils.blankToDefault(item.getProductCode(), "未知");
            int net = (item.getQty() == null ? 0 : item.getQty()) - (item.getReturnedQty() == null ? 0 : item.getReturnedQty());
            qtyByProduct.computeIfAbsent(code, key -> new long[1])[0] += net;
            nameByProduct.putIfAbsent(code, StringUtils.blankToDefault(item.getProductName(), "未知商品"));
        }
        return qtyByProduct.entrySet().stream()
            .sorted(Map.Entry.<String, long[]>comparingByValue(Comparator.comparingLong(arr -> arr[0])).reversed())
            .limit(TOP_SIZE)
            .map(entry -> {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("productCode", entry.getKey());
                item.put("productName", nameByProduct.get(entry.getKey()));
                item.put("netQty", entry.getValue()[0]);
                return item;
            })
            .toList();
    }

    /**
     * 最近销售流水（新单闪点滚动用）
     */
    private List<Map<String, Object>> recentOrders(Map<Long, Store> storeMap, UserScope scope,
                                                   ScreenChannel channel) {
        QueryWrapper<SaleOrder> wrapper = new QueryWrapper<SaleOrder>()
            .ne("status", "voided")
            .orderByDesc("id")
            .last("limit " + RECENT_SIZE);
        ScreenOrderQuery.applyChannel(wrapper, channel);
        userScopeService.applyStoreQuery(wrapper, "merchant_id", "store_id", scope);
        List<SaleOrder> orders = saleOrderMapper.selectList(wrapper);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (SaleOrder order : orders) {
            Store store = storeMap.get(order.getStoreId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", order.getId());
            row.put("orderNo", order.getOrderNo());
            row.put("storeName", store == null ? "未知门店" : store.getName());
            row.put("totalQty", order.getTotalQty());
            row.put("totalAmount", order.getTotalAmount());
            row.put("source", order.getSource());
            row.put("createTime", order.getCreateTime());
            rows.add(row);
        }
        return rows;
    }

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
}
