package org.dromara.fawrs.mall.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.mall.domain.MallOrder;
import org.dromara.fawrs.mall.domain.MallOrderItem;
import org.dromara.fawrs.mall.mapper.MallOrderItemMapper;
import org.dromara.fawrs.mall.mapper.MallOrderMapper;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.org.service.WarehouseAccessService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class StoreMallOrderQueryService {

    private final MallOrderMapper orderMapper;
    private final MallOrderItemMapper itemMapper;
    private final StoreMapper storeMapper;
    private final WarehouseAccessService warehouseAccess;

    public TableDataInfo<Map<String, Object>> page(StoreLoginUser user, Long warehouseId,
                                                   String status, String keyword,
                                                   PageQuery pageQuery) {
        warehouseAccess.requireWarehouse(user, warehouseId);
        LambdaQueryWrapper<MallOrder> wrapper = new LambdaQueryWrapper<MallOrder>()
            .eq(MallOrder::getTenantId, user.getTenantId())
            .eq(StringUtils.isNotBlank(status), MallOrder::getStatus, status)
            .and(StringUtils.isNotBlank(keyword), query -> query
                .like(MallOrder::getExternalOrderNo, keyword.trim())
                .or().like(MallOrder::getSalespersonName, keyword.trim()))
            .orderByAsc(MallOrder::getId);
        if (StringUtils.isBlank(status)) {
            wrapper.in(MallOrder::getStatus, MallOrder.STATUS_PENDING, MallOrder.STATUS_PARTIAL);
        }

        Page<MallOrder> orderPage = orderMapper.selectPage(pageQuery.build(), wrapper);
        List<Long> orderIds = orderPage.getRecords().stream().map(MallOrder::getId).toList();
        Map<Long, List<MallOrderItem>> itemsByOrder = orderIds.isEmpty() ? Map.of()
            : itemMapper.selectList(new LambdaQueryWrapper<MallOrderItem>()
                .in(MallOrderItem::getOrderId, orderIds)
                .orderByAsc(MallOrderItem::getId))
            .stream().collect(Collectors.groupingBy(MallOrderItem::getOrderId));

        List<Map<String, Object>> records = new ArrayList<>();
        for (MallOrder order : orderPage.getRecords()) {
            records.add(orderRow(order, itemsByOrder.getOrDefault(order.getId(), List.of())));
        }
        Page<Map<String, Object>> responsePage = new Page<>(orderPage.getCurrent(), orderPage.getSize(),
            orderPage.getTotal());
        responsePage.setRecords(records);
        return TableDataInfo.build(responsePage);
    }

    public Map<String, Object> detail(StoreLoginUser user, Long orderId) {
        if (warehouseAccess.visibleWarehouses(user.getUserId()).isEmpty()) {
            throw new ServiceException("无权查看商城履约订单", 403);
        }
        MallOrder order = orderMapper.selectOne(new LambdaQueryWrapper<MallOrder>()
            .eq(MallOrder::getId, orderId)
            .eq(MallOrder::getTenantId, user.getTenantId())
            .last("limit 1"));
        if (order == null) {
            throw new ServiceException("商城履约单不存在", 404);
        }
        List<MallOrderItem> items = itemMapper.selectList(new LambdaQueryWrapper<MallOrderItem>()
            .eq(MallOrderItem::getOrderId, orderId)
            .orderByAsc(MallOrderItem::getId));
        Map<String, Object> result = orderRow(order, items);
        result.put("storeName", storeName(order.getStoreId()));
        return result;
    }

    private Map<String, Object> orderRow(MallOrder order, List<MallOrderItem> items) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("order", order);
        row.put("items", items);
        row.put("orderedQty", items.stream().mapToInt(MallOrderItem::getOrderedQty).sum());
        row.put("shippedQty", items.stream().mapToInt(MallOrderItem::getShippedQty).sum());
        row.put("remainingQty", items.stream()
            .mapToInt(item -> Math.max(0, item.getOrderedQty() - item.getShippedQty())).sum());
        return row;
    }

    private String storeName(Long storeId) {
        if (storeId == null) {
            return null;
        }
        Store store = storeMapper.selectById(storeId);
        return store == null ? null : store.getName();
    }
}
