package org.dromara.fawrs.mall.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.mall.domain.MallOrder;
import org.dromara.fawrs.mall.domain.MallOrderItem;
import org.dromara.fawrs.mall.mapper.MallOrderItemMapper;
import org.dromara.fawrs.mall.mapper.MallOrderMapper;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.mapper.SaleOrderItemMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MallScreenEventService {

    private final MallOrderMapper mallOrderMapper;
    private final MallOrderItemMapper mallOrderItemMapper;
    private final SaleOrderMapper saleOrderMapper;
    private final SaleOrderItemMapper saleOrderItemMapper;
    private final StoreMapper storeMapper;
    private final UserScopeService userScopeService;

    public List<Map<String, Object>> recent(int limit) {
        int size = Math.max(1, Math.min(100, limit));
        List<Map<String, Object>> events = new ArrayList<>();
        events.addAll(importEvents(size));
        events.addAll(reportEvents(size));
        return events.stream()
            .sorted(Comparator.comparing(event -> (LocalDateTime) event.get("createTime"),
                Comparator.nullsLast(Comparator.reverseOrder())))
            .limit(size)
            .toList();
    }

    private List<Map<String, Object>> importEvents(int limit) {
        LambdaQueryWrapper<MallOrder> wrapper = new LambdaQueryWrapper<MallOrder>()
            .eq(MallOrder::getTenantId, LoginHelper.getTenantId())
            .orderByDesc(MallOrder::getId)
            .last("limit " + limit);
        userScopeService.applyStoreQuery(wrapper, MallOrder::getMerchantId,
            MallOrder::getStoreId, userScopeService.current());
        List<MallOrder> orders = mallOrderMapper.selectList(wrapper);
        if (orders.isEmpty()) {
            return List.of();
        }
        Map<Long, List<MallOrderItem>> itemsByOrder = mallOrderItemMapper.selectList(
                new LambdaQueryWrapper<MallOrderItem>()
                    .in(MallOrderItem::getOrderId, orders.stream().map(MallOrder::getId).toList()))
            .stream().collect(Collectors.groupingBy(MallOrderItem::getOrderId));
        return orders.stream().map(order -> {
            List<MallOrderItem> items = itemsByOrder.getOrDefault(order.getId(), List.of());
            Map<String, Object> event = baseEvent("MALL_IMPORT", order.getExternalOrderNo(),
                order.getCreateTime());
            event.put("externalOrderNo", order.getExternalOrderNo());
            event.put("qty", items.stream().mapToInt(MallOrderItem::getOrderedQty).sum());
            event.put("productSummary", mallSummary(items));
            return event;
        }).toList();
    }

    private List<Map<String, Object>> reportEvents(int limit) {
        LambdaQueryWrapper<SaleOrder> wrapper = new LambdaQueryWrapper<SaleOrder>()
            .eq(SaleOrder::getBusinessChannel, "MALL")
            .ne(SaleOrder::getStatus, "voided")
            .orderByDesc(SaleOrder::getId)
            .last("limit " + limit);
        userScopeService.applyStoreQuery(wrapper, SaleOrder::getMerchantId,
            SaleOrder::getStoreId, userScopeService.current());
        List<SaleOrder> orders = saleOrderMapper.selectList(wrapper);
        if (orders.isEmpty()) {
            return List.of();
        }
        List<Long> orderIds = orders.stream().map(SaleOrder::getId).toList();
        Map<Long, List<SaleOrderItem>> itemsByOrder = saleOrderItemMapper.selectList(
                new LambdaQueryWrapper<SaleOrderItem>().in(SaleOrderItem::getOrderId, orderIds))
            .stream().collect(Collectors.groupingBy(SaleOrderItem::getOrderId));
        List<Long> warehouseIds = orders.stream().map(SaleOrder::getWarehouseId)
            .filter(java.util.Objects::nonNull).distinct().toList();
        Map<Long, Store> warehouses = warehouseIds.isEmpty() ? Map.of()
            : storeMapper.selectList(new LambdaQueryWrapper<Store>().in(Store::getId, warehouseIds))
                .stream().collect(Collectors.toMap(Store::getId, Function.identity()));
        return orders.stream().map(order -> {
            List<SaleOrderItem> items = itemsByOrder.getOrDefault(order.getId(), List.of());
            Store warehouse = warehouses.get(order.getWarehouseId());
            Map<String, Object> event = baseEvent("MALL_REPORT", order.getOrderNo(), order.getCreateTime());
            event.put("externalOrderNo", order.getExternalOrderNo());
            event.put("qty", order.getTotalQty());
            event.put("warehouseId", order.getWarehouseId());
            event.put("warehouseName", warehouse == null ? null : warehouse.getName());
            event.put("productSummary", saleSummary(items));
            return event;
        }).toList();
    }

    private Map<String, Object> baseEvent(String type, String orderNo, LocalDateTime createTime) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("eventType", type);
        event.put("orderNo", orderNo);
        event.put("createTime", createTime);
        return event;
    }

    private String mallSummary(List<MallOrderItem> items) {
        return items.stream().limit(3)
            .map(item -> StringUtils.blankToDefault(item.getProductName(), item.getProductCode())
                + " " + StringUtils.blankToDefault(item.getColorName(), "")
                + "/" + StringUtils.blankToDefault(item.getSizeName(), "")
                + " ×" + item.getOrderedQty())
            .collect(Collectors.joining("；"));
    }

    private String saleSummary(List<SaleOrderItem> items) {
        return items.stream().limit(3)
            .map(item -> StringUtils.blankToDefault(item.getProductName(), item.getProductCode())
                + " " + StringUtils.blankToDefault(item.getColorName(), "")
                + "/" + StringUtils.blankToDefault(item.getSizeName(), "")
                + " ×" + item.getQty())
            .collect(Collectors.joining("；"));
    }
}
