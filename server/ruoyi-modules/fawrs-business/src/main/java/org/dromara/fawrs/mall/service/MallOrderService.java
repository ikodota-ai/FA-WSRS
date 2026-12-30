package org.dromara.fawrs.mall.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.mall.domain.MallImportRow;
import org.dromara.fawrs.mall.domain.MallOrder;
import org.dromara.fawrs.mall.domain.MallOrderChangeLog;
import org.dromara.fawrs.mall.domain.MallOrderItem;
import org.dromara.fawrs.mall.domain.WarehouseOrderException;
import org.dromara.fawrs.mall.domain.WarehouseShipment;
import org.dromara.fawrs.mall.mapper.MallImportRowMapper;
import org.dromara.fawrs.mall.mapper.MallOrderChangeLogMapper;
import org.dromara.fawrs.mall.mapper.MallOrderItemMapper;
import org.dromara.fawrs.mall.mapper.MallOrderMapper;
import org.dromara.fawrs.mall.mapper.WarehouseOrderExceptionMapper;
import org.dromara.fawrs.mall.mapper.WarehouseShipmentMapper;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MallOrderService {

    private final MallOrderMapper orderMapper;
    private final MallOrderItemMapper itemMapper;
    private final MallImportRowMapper importRowMapper;
    private final WarehouseShipmentMapper shipmentMapper;
    private final WarehouseOrderExceptionMapper exceptionMapper;
    private final MallOrderChangeLogMapper changeLogMapper;
    private final UserScopeService userScopeService;

    public TableDataInfo<Map<String, Object>> page(PageQuery pageQuery, String status, String keyword) {
        String tenantId = LoginHelper.getTenantId();
        UserScope scope = userScopeService.current();
        LambdaQueryWrapper<MallOrder> wrapper = new LambdaQueryWrapper<MallOrder>()
            .eq(MallOrder::getTenantId, tenantId)
            .eq(StringUtils.isNotBlank(status), MallOrder::getStatus, status)
            .and(StringUtils.isNotBlank(keyword), query -> query
                .like(MallOrder::getExternalOrderNo, keyword.trim())
                .or().like(MallOrder::getSalespersonName, keyword.trim()))
            .orderByDesc(MallOrder::getId);
        userScopeService.applyStoreQuery(wrapper, MallOrder::getMerchantId, MallOrder::getStoreId, scope);
        Page<MallOrder> orderPage = orderMapper.selectPage(pageQuery.build(), wrapper);

        List<Long> orderIds = orderPage.getRecords().stream().map(MallOrder::getId).toList();
        Map<Long, List<MallOrderItem>> itemsByOrder = orderIds.isEmpty() ? Map.of()
            : itemMapper.selectList(new LambdaQueryWrapper<MallOrderItem>()
                .in(MallOrderItem::getOrderId, orderIds)
                .orderByAsc(MallOrderItem::getId))
            .stream().collect(Collectors.groupingBy(MallOrderItem::getOrderId));

        List<Map<String, Object>> records = new ArrayList<>();
        for (MallOrder order : orderPage.getRecords()) {
            List<MallOrderItem> items = itemsByOrder.getOrDefault(order.getId(), List.of());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("order", order);
            row.put("items", items);
            row.put("orderedQty", items.stream().mapToInt(MallOrderItem::getOrderedQty).sum());
            row.put("shippedQty", items.stream().mapToInt(MallOrderItem::getShippedQty).sum());
            records.add(row);
        }
        Page<Map<String, Object>> responsePage = new Page<>(orderPage.getCurrent(), orderPage.getSize(),
            orderPage.getTotal());
        responsePage.setRecords(records);
        return TableDataInfo.build(responsePage);
    }

    public Map<String, Object> detail(Long orderId) {
        MallOrder order = getVisibleOrder(orderId);
        List<MallOrderItem> items = itemMapper.selectList(new LambdaQueryWrapper<MallOrderItem>()
            .eq(MallOrderItem::getOrderId, orderId)
            .orderByAsc(MallOrderItem::getId));
        List<MallImportRow> skippedRows = importRowMapper.selectList(new LambdaQueryWrapper<MallImportRow>()
            .eq(MallImportRow::getTenantId, order.getTenantId())
            .eq(MallImportRow::getExternalOrderNo, order.getExternalOrderNo())
            .ne(MallImportRow::getResultStatus, MallImportRow.RESULT_IMPORTED)
            .orderByAsc(MallImportRow::getRowNo));
        List<WarehouseShipment> shipments = shipmentMapper.selectList(new LambdaQueryWrapper<WarehouseShipment>()
            .eq(WarehouseShipment::getMallOrderId, orderId)
            .orderByDesc(WarehouseShipment::getId));
        List<WarehouseOrderException> exceptions = exceptionMapper.selectList(
            new LambdaQueryWrapper<WarehouseOrderException>()
                .eq(WarehouseOrderException::getOrderId, orderId)
                .orderByDesc(WarehouseOrderException::getId));
        List<MallOrderChangeLog> changes = changeLogMapper.selectList(
            new LambdaQueryWrapper<MallOrderChangeLog>()
                .eq(MallOrderChangeLog::getOrderId, orderId)
                .orderByDesc(MallOrderChangeLog::getId));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("order", order);
        result.put("items", items);
        result.put("skippedRows", skippedRows);
        result.put("shipments", shipments);
        result.put("exceptions", exceptions);
        result.put("changes", changes);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public MallOrder cancel(Long orderId, String reason) {
        MallOrder order = getVisibleOrder(orderId);
        requireReason(reason);
        if (!MallOrder.STATUS_PENDING.equals(order.getStatus())) {
            throw new ServiceException("只有未发货订单可以取消；部分发货请关闭未发余量");
        }
        order.setStatus(MallOrder.STATUS_CANCELLED);
        order.setCancelReason(StringUtils.left(reason.trim(), 500));
        order.setClosedTime(LocalDateTime.now());
        order.setUpdateTime(LocalDateTime.now());
        orderMapper.updateById(order);
        return order;
    }

    @Transactional(rollbackFor = Exception.class)
    public MallOrder closeRemainder(Long orderId, String reason) {
        MallOrder order = getVisibleOrder(orderId);
        requireReason(reason);
        if (!MallOrder.STATUS_PARTIAL.equals(order.getStatus())) {
            throw new ServiceException("只有部分发货订单可以关闭未发余量");
        }
        order.setStatus(MallOrder.STATUS_CLOSED);
        order.setCloseReason(StringUtils.left(reason.trim(), 500));
        order.setClosedTime(LocalDateTime.now());
        order.setUpdateTime(LocalDateTime.now());
        orderMapper.updateById(order);
        return order;
    }

    @Transactional(rollbackFor = Exception.class)
    public MallOrderItem adjustItem(Long orderItemId, Integer orderedQty, String reason) {
        requireReason(reason);
        if (orderedQty == null || orderedQty <= 0) {
            throw new ServiceException("订购数量必须为正整数");
        }
        MallOrderItem item = itemMapper.selectById(orderItemId);
        if (item == null) {
            throw new ServiceException("订单明细不存在", 404);
        }
        MallOrder order = getVisibleOrder(item.getOrderId());
        if (MallOrder.STATUS_CANCELLED.equals(order.getStatus())
            || MallOrder.STATUS_CLOSED.equals(order.getStatus())) {
            throw new ServiceException("已取消或关闭的订单不能调整");
        }
        if (orderedQty < item.getShippedQty()) {
            throw new ServiceException("订购数量不能低于已发货数量 " + item.getShippedQty());
        }
        int before = item.getOrderedQty();
        if (before == orderedQty) {
            return item;
        }
        item.setOrderedQty(orderedQty);
        item.setUpdateTime(LocalDateTime.now());
        itemMapper.updateById(item);

        MallOrderChangeLog log = new MallOrderChangeLog();
        log.setTenantId(order.getTenantId());
        log.setOrderId(order.getId());
        log.setOrderItemId(item.getId());
        log.setBeforeQty(before);
        log.setAfterQty(orderedQty);
        log.setReason(StringUtils.left(reason.trim(), 500));
        log.setOperatorId(LoginHelper.getUserId());
        log.setOperatorName(StringUtils.left(LoginHelper.getUsername(), 64));
        log.setCreateTime(LocalDateTime.now());
        changeLogMapper.insert(log);
        refreshOrderStatus(order);
        return item;
    }

    private void refreshOrderStatus(MallOrder order) {
        List<MallOrderItem> items = itemMapper.selectList(new LambdaQueryWrapper<MallOrderItem>()
            .eq(MallOrderItem::getOrderId, order.getId()));
        int ordered = items.stream().mapToInt(MallOrderItem::getOrderedQty).sum();
        int shipped = items.stream().mapToInt(MallOrderItem::getShippedQty).sum();
        String status = MallOrder.deriveStatus(ordered, shipped, false);
        if (!Objects.equals(status, order.getStatus())) {
            order.setStatus(status);
            order.setUpdateTime(LocalDateTime.now());
            orderMapper.updateById(order);
        }
    }

    private MallOrder getVisibleOrder(Long orderId) {
        MallOrder order = orderMapper.selectOne(new LambdaQueryWrapper<MallOrder>()
            .eq(MallOrder::getId, orderId)
            .eq(MallOrder::getTenantId, LoginHelper.getTenantId())
            .last("limit 1"));
        if (order == null) {
            throw new ServiceException("商城履约单不存在", 404);
        }
        UserScope scope = userScopeService.current();
        userScopeService.checkStoreVisible(scope, order.getMerchantId(), order.getStoreId());
        return order;
    }

    private void requireReason(String reason) {
        if (StringUtils.isBlank(reason)) {
            throw new ServiceException("请填写操作原因");
        }
    }
}
