package org.dromara.fawrs.screen;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.mall.domain.MallOrder;
import org.dromara.fawrs.mall.domain.MallOrderItem;
import org.dromara.fawrs.mall.mapper.MallOrderItemMapper;
import org.dromara.fawrs.mall.mapper.MallOrderMapper;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.domain.SaleReturnItem;
import org.dromara.fawrs.sales.domain.SaleReturnOrder;
import org.dromara.fawrs.sales.mapper.SaleOrderItemMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnItemMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnOrderMapper;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ScreenEventService {

    private final MallOrderMapper mallOrderMapper;
    private final MallOrderItemMapper mallOrderItemMapper;
    private final SaleOrderMapper saleOrderMapper;
    private final SaleOrderItemMapper saleOrderItemMapper;
    private final SaleReturnOrderMapper returnOrderMapper;
    private final SaleReturnItemMapper returnItemMapper;
    private final StoreMapper storeMapper;
    private final UserScopeService userScopeService;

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

    private List<ScreenEventView> saleEvents(ScreenChannel channel, int size, UserScope scope) {
        QueryWrapper<SaleOrder> wrapper = new QueryWrapper<SaleOrder>()
            .ne("status", "voided")
            .orderByDesc("id")
            .last("limit " + size);
        ScreenOrderQuery.applyChannel(wrapper, channel);
        userScopeService.applyStoreQuery(wrapper, "merchant_id", "store_id", scope);
        List<SaleOrder> orders = saleOrderMapper.selectList(wrapper);
        if (orders.isEmpty()) {
            return List.of();
        }

        List<Long> orderIds = orders.stream().map(SaleOrder::getId).toList();
        Map<Long, List<SaleOrderItem>> itemsByOrder = saleOrderItemMapper.selectList(
                new QueryWrapper<SaleOrderItem>().in("order_id", orderIds))
            .stream().collect(Collectors.groupingBy(SaleOrderItem::getOrderId));
        Map<Long, Store> stores = loadStores(orders.stream()
            .flatMap(order -> java.util.stream.Stream.of(order.getStoreId(), order.getWarehouseId()))
            .toList());

        return orders.stream().map(order -> {
            List<SaleOrderItem> items = itemsByOrder.getOrDefault(order.getId(), List.of());
            Store store = stores.get(order.getStoreId());
            Store warehouse = stores.get(order.getWarehouseId());
            return new ScreenEventView(
                "SALE:" + order.getId(),
                order.getBusinessChannel() + "_REPORT",
                order.getBusinessChannel(),
                "SALE",
                order.getOrderNo(),
                null,
                order.getExternalOrderNo(),
                order.getId(),
                orgName(store),
                order.getWarehouseId(),
                warehouseName(warehouse),
                order.getReportOperatorName(),
                saleSummary(items),
                nullToZero(order.getTotalQty()),
                order.getTotalAmount(),
                order.getCreateTime());
        }).toList();
    }

    private List<ScreenEventView> returnEvents(ScreenChannel channel, int size, UserScope scope) {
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
        if (returns.isEmpty()) {
            return List.of();
        }

        List<Long> orderIds = returns.stream().map(SaleReturnOrder::getOrderId)
            .filter(Objects::nonNull).distinct().toList();
        if (orderIds.isEmpty()) {
            return List.of();
        }
        QueryWrapper<SaleOrder> orderWrapper = new QueryWrapper<SaleOrder>()
            .in("id", orderIds);
        ScreenOrderQuery.applyChannel(orderWrapper, channel);
        userScopeService.applyStoreQuery(orderWrapper, "merchant_id", "store_id", scope);
        Map<Long, SaleOrder> orders = saleOrderMapper.selectList(orderWrapper).stream()
            .collect(Collectors.toMap(SaleOrder::getId, Function.identity()));
        List<SaleReturnItem> returnItems = returnItemMapper.selectList(
            new QueryWrapper<SaleReturnItem>().in("return_id",
                returns.stream().map(SaleReturnOrder::getId).toList()));
        Map<Long, List<SaleReturnItem>> itemsByReturn;
        if (returns.size() == 1) {
            itemsByReturn = Map.of(returns.get(0).getId(), returnItems);
        } else {
            itemsByReturn = returnItems.stream()
                .collect(Collectors.groupingBy(SaleReturnItem::getReturnId));
        }
        Map<Long, Store> stores = loadStores(orders.values().stream()
            .flatMap(order -> java.util.stream.Stream.of(order.getStoreId(), order.getWarehouseId()))
            .toList());

        return returns.stream()
            .filter(returnOrder -> {
                SaleOrder order = orders.get(returnOrder.getOrderId());
                return order != null && channel.saleChannels().contains(order.getBusinessChannel());
            })
            .map(returnOrder -> {
                SaleOrder order = orders.get(returnOrder.getOrderId());
                List<SaleReturnItem> items = itemsByReturn.getOrDefault(returnOrder.getId(), List.of());
                Store store = stores.get(order.getStoreId());
                Store warehouse = stores.get(order.getWarehouseId());
                BigDecimal amount = returnOrder.getTotalAmount();
                return new ScreenEventView(
                    "RETURN:" + returnOrder.getId(),
                    order.getBusinessChannel() + "_RETURN",
                    order.getBusinessChannel(),
                    "RETURN",
                    order.getOrderNo(),
                    returnOrder.getReturnNo(),
                    order.getExternalOrderNo(),
                    order.getId(),
                    orgName(store),
                    order.getWarehouseId(),
                    warehouseName(warehouse),
                    returnOrder.getOperatorName(),
                    returnSummary(items),
                    -Math.abs(nullToZero(returnOrder.getTotalQty())),
                    amount == null ? null : amount.abs().negate(),
                    returnOrder.getCreateTime());
            }).toList();
    }

    private List<ScreenEventView> importEvents(int size, UserScope scope) {
        QueryWrapper<MallOrder> wrapper = new QueryWrapper<MallOrder>()
            .orderByDesc("id")
            .last("limit " + size);
        userScopeService.applyStoreQuery(wrapper, "merchant_id", "store_id", scope);
        List<MallOrder> orders = mallOrderMapper.selectList(wrapper);
        if (orders.isEmpty()) {
            return List.of();
        }

        List<Long> orderIds = orders.stream().map(MallOrder::getId).toList();
        Map<Long, List<MallOrderItem>> itemsByOrder = mallOrderItemMapper.selectList(
                new QueryWrapper<MallOrderItem>().in("order_id", orderIds))
            .stream().collect(Collectors.groupingBy(MallOrderItem::getOrderId));
        Map<Long, Store> stores = loadStores(orders.stream().map(MallOrder::getStoreId).toList());

        return orders.stream().map(order -> {
            List<MallOrderItem> items = itemsByOrder.getOrDefault(order.getId(), List.of());
            Store store = stores.get(order.getStoreId());
            return new ScreenEventView(
                "IMPORT:" + order.getId(),
                "MALL_IMPORT",
                "MALL",
                "IMPORT",
                order.getExternalOrderNo(),
                null,
                order.getExternalOrderNo(),
                null,
                orgName(store),
                null,
                null,
                null,
                mallSummary(items),
                items.stream().mapToInt(item -> nullToZero(item.getOrderedQty())).sum(),
                null,
                order.getCreateTime());
        }).toList();
    }

    private Map<Long, Store> loadStores(Collection<Long> ids) {
        List<Long> storeIds = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (storeIds.isEmpty()) {
            return Map.of();
        }
        return storeMapper.selectList(new QueryWrapper<Store>().in("id", storeIds)).stream()
            .collect(Collectors.toMap(Store::getId, Function.identity()));
    }

    private String orgName(Store store) {
        return store == null ? "未知门店" : store.getName();
    }

    private String warehouseName(Store warehouse) {
        return warehouse == null ? null : warehouse.getName();
    }

    private int nullToZero(Integer value) {
        return value == null ? 0 : value;
    }

    private String saleSummary(List<SaleOrderItem> items) {
        return items.stream().limit(3)
            .map(item -> productName(item.getProductName(), item.getProductCode())
                + " " + colorAndSize(item.getColorName(), item.getSizeName())
                + " ×" + nullToZero(item.getQty()))
            .collect(Collectors.joining("；"));
    }

    private String returnSummary(List<SaleReturnItem> items) {
        return items.stream().limit(3)
            .map(item -> productName(item.getProductName(), item.getProductCode())
                + " " + colorAndSize(item.getColorName(), item.getSizeName())
                + " ×" + nullToZero(item.getQty()))
            .collect(Collectors.joining("；"));
    }

    private String mallSummary(List<MallOrderItem> items) {
        return items.stream().limit(3)
            .map(item -> productName(item.getProductName(), item.getProductCode())
                + " " + colorAndSize(item.getColorName(), item.getSizeName())
                + " ×" + nullToZero(item.getOrderedQty()))
            .collect(Collectors.joining("；"));
    }

    private String productName(String productName, String productCode) {
        return StringUtils.blankToDefault(productName, productCode);
    }

    private String colorAndSize(String colorName, String sizeName) {
        return StringUtils.blankToDefault(colorName, "") + "/"
            + StringUtils.blankToDefault(sizeName, "");
    }
}
