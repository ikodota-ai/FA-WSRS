package org.dromara.fawrs.sales.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeOperationLog;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeCodeCycleMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeCodeOperationLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleReturnCode;
import org.dromara.fawrs.sales.domain.SaleReturnItem;
import org.dromara.fawrs.sales.domain.SaleReturnOrder;
import org.dromara.fawrs.sales.dto.AfterSaleCodeView;
import org.dromara.fawrs.sales.dto.AfterSaleOrderView;
import org.dromara.fawrs.sales.dto.AfterSaleQuery;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnCodeMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnItemMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnOrderMapper;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 售后中心：退货单、具体溯源码、支付结果和人工操作审计。
 */
@Service
@RequiredArgsConstructor
public class AfterSaleQueryService {

    private final SaleReturnOrderMapper returnOrderMapper;
    private final SaleReturnItemMapper returnItemMapper;
    private final SaleReturnCodeMapper returnCodeMapper;
    private final SaleOrderMapper orderMapper;
    private final QrcodeCodeCycleMapper cycleMapper;
    private final QrcodePaymentOrderMapper paymentMapper;
    private final QrcodeUniqueCodeMapper codeMapper;
    private final QrcodeCodeOperationLogMapper operationLogMapper;
    private final SalespersonMapper salespersonMapper;
    private final MerchantMapper merchantMapper;
    private final StoreMapper storeMapper;
    private final UserScopeService userScopeService;

    public TableDataInfo<AfterSaleOrderView> page(AfterSaleQuery query, PageQuery pageQuery) {
        LambdaQueryWrapper<SaleReturnOrder> wrapper = buildWrapper(query);
        if (wrapper == null) {
            return emptyPage(pageQuery);
        }
        Page<SaleReturnOrder> page = returnOrderMapper.selectPage(pageQuery.build(), wrapper);
        List<AfterSaleOrderView> views = enrich(page.getRecords());
        Page<AfterSaleOrderView> result = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        result.setRecords(views);
        return TableDataInfo.build(result);
    }

    public Map<String, Object> detail(Long returnId) {
        SaleReturnOrder returnOrder = returnOrderMapper.selectById(returnId);
        if (returnOrder == null) {
            throw new ServiceException("退货单不存在", 404);
        }
        SaleOrder order = orderMapper.selectById(returnOrder.getOrderId());
        if (order != null) {
            userScopeService.checkStoreVisible(userScopeService.current(), order.getMerchantId(), order.getStoreId());
        }
        AfterSaleOrderView view = enrich(List.of(returnOrder)).get(0);
        List<SaleReturnItem> items = returnItemMapper.selectList(new LambdaQueryWrapper<SaleReturnItem>()
            .eq(SaleReturnItem::getReturnId, returnId)
            .orderByAsc(SaleReturnItem::getId));
        List<Long> codeIds = view.getCodes().stream()
            .map(AfterSaleCodeView::getCodeId)
            .filter(java.util.Objects::nonNull)
            .distinct()
            .toList();
        List<QrcodeCodeOperationLog> operations = codeIds.isEmpty() ? List.of()
            : operationLogMapper.selectList(new LambdaQueryWrapper<QrcodeCodeOperationLog>()
                .in(QrcodeCodeOperationLog::getCodeId, codeIds)
                .orderByDesc(QrcodeCodeOperationLog::getCreateTime));
        Map<String, Object> result = new HashMap<>();
        result.put("order", view);
        result.put("returnOrder", returnOrder);
        result.put("items", items);
        result.put("codes", view.getCodes());
        result.put("operations", operations);
        result.put("legacyQuantity", Boolean.TRUE.equals(view.getLegacyQuantity()));
        result.put("orderNo", view.getOrderNo());
        return result;
    }

    public List<AfterSaleCodeView> exportRows(AfterSaleQuery query) {
        LambdaQueryWrapper<SaleReturnOrder> wrapper = buildWrapper(query);
        if (wrapper == null) {
            return List.of();
        }
        List<SaleReturnOrder> orders = returnOrderMapper.selectList(wrapper);
        return enrich(orders).stream()
            .flatMap(order -> order.getCodes().stream())
            .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public void reactivate(Long codeId, String reason) {
        String trimmed = StringUtils.trim(reason);
        if (trimmed == null || trimmed.length() < 5 || trimmed.length() > 500) {
            throw new ServiceException("重新激活原因需为 5-500 个字符");
        }
        QrcodeUniqueCode code = codeMapper.selectOne(new LambdaQueryWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getId, codeId)
            .last("for update"));
        if (code == null) {
            throw new ServiceException("溯源码不存在", 404);
        }
        if (QrcodeUniqueCode.STATUS_UNREPORTED.equals(code.getStatus())) {
            throw new ServiceException("当前无需重新激活");
        }
        if (!QrcodeUniqueCode.STATUS_CLAIMED.equals(code.getStatus()) || !"1".equals(code.getReturnFlag())) {
            throw new ServiceException("仅支持历史已领奖且已退货的异常码重新激活");
        }
        if (StringUtils.isNotBlank(code.getClaimInflightNo())) {
            throw new ServiceException("该码仍有奖励发放处理中，不能重新激活");
        }
        QrcodeCodeCycle cycle = code.getCurrentCycleId() == null ? null
            : cycleMapper.selectById(code.getCurrentCycleId());
        SaleOrder order = null;
        if (cycle != null) {
            QrcodePaymentOrder active = paymentMapper.selectOne(new LambdaQueryWrapper<QrcodePaymentOrder>()
                .eq(QrcodePaymentOrder::getCycleId, cycle.getId())
                .in(QrcodePaymentOrder::getStatus, QrcodePaymentOrder.STATUS_PROCESSING,
                    QrcodePaymentOrder.STATUS_UNKNOWN)
                .last("limit 1"));
            if (active != null) {
                throw new ServiceException("该码仍有支付处理中或结果待确认，不能重新激活");
            }
            order = orderMapper.selectById(cycle.getOrderId());
        }
        UserScope scope = userScopeService.current();
        if (order != null) {
            userScopeService.checkStoreVisible(scope, order.getMerchantId(), order.getStoreId());
        } else if (!scope.all()) {
            throw new ServiceException("原销售单缺失，无法核验数据权限", 403);
        }
        LocalDateTime now = LocalDateTime.now();
        int updated = codeMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getId, codeId)
            .eq(QrcodeUniqueCode::getStatus, QrcodeUniqueCode.STATUS_CLAIMED)
            .eq(QrcodeUniqueCode::getReturnFlag, "1")
            .set(QrcodeUniqueCode::getStatus, QrcodeUniqueCode.STATUS_UNREPORTED)
            .set(QrcodeUniqueCode::getClaimUser, null)
            .set(QrcodeUniqueCode::getClaimAmount, null)
            .set(QrcodeUniqueCode::getClaimTime, null)
            .set(QrcodeUniqueCode::getClaimBindId, null)
            .set(QrcodeUniqueCode::getClaimInflightNo, null)
            .set(QrcodeUniqueCode::getUpdateTime, now));
        if (updated == 0) {
            throw new ServiceException("溯源码状态已变化，请刷新后重试");
        }
        QrcodeCodeOperationLog log = new QrcodeCodeOperationLog();
        log.setTenantId(code.getTenantId());
        log.setCodeId(codeId);
        log.setCycleId(code.getCurrentCycleId());
        log.setAction(QrcodeCodeOperationLog.ACTION_MANUAL_REACTIVATE);
        log.setReason(trimmed);
        log.setOperatorId(LoginHelper.getUserId());
        log.setOperatorName(LoginHelper.getUsername());
        log.setCreateTime(now);
        operationLogMapper.insert(log);
    }

    private LambdaQueryWrapper<SaleReturnOrder> buildWrapper(AfterSaleQuery query) {
        AfterSaleQuery filter = query == null ? new AfterSaleQuery() : query;
        LambdaQueryWrapper<SaleReturnOrder> wrapper = new LambdaQueryWrapper<SaleReturnOrder>()
            .like(StringUtils.isNotBlank(filter.getReturnNo()), SaleReturnOrder::getReturnNo, filter.getReturnNo())
            .ge(filter.getStartDate() != null, SaleReturnOrder::getCreateTime,
                filter.getStartDate() == null ? null : filter.getStartDate().atStartOfDay())
            .lt(filter.getEndDate() != null, SaleReturnOrder::getCreateTime,
                filter.getEndDate() == null ? null : filter.getEndDate().plusDays(1).atStartOfDay())
            .orderByDesc(SaleReturnOrder::getId);
        UserScope scope = userScopeService.current();
        if (!scope.all()) {
            if (scope.isEmpty()) {
                return null;
            }
            wrapper.inSql(SaleReturnOrder::getOrderId,
                "select id from sale_order where " + userScopeService.storeScopeSql(scope, "merchant_id", "store_id"));
        }
        if (StringUtils.isNotBlank(filter.getOrderNo()) || filter.getStoreId() != null
            || filter.getMerchantId() != null || StringUtils.isNotBlank(filter.getBusinessChannel())) {
            List<SaleOrder> orders = orderMapper.selectList(new LambdaQueryWrapper<SaleOrder>()
                .select(SaleOrder::getId)
                .like(StringUtils.isNotBlank(filter.getOrderNo()), SaleOrder::getOrderNo, filter.getOrderNo())
                .eq(filter.getStoreId() != null, SaleOrder::getStoreId, filter.getStoreId())
                .eq(filter.getMerchantId() != null, SaleOrder::getMerchantId, filter.getMerchantId())
                .eq(StringUtils.isNotBlank(filter.getBusinessChannel()),
                    SaleOrder::getBusinessChannel, filter.getBusinessChannel()));
            List<Long> orderIds = orders.stream().map(SaleOrder::getId).toList();
            if (orderIds.isEmpty()) {
                return null;
            }
            wrapper.in(SaleReturnOrder::getOrderId, orderIds);
        }
        if (StringUtils.isNotBlank(filter.getCodeValue())) {
            List<Long> returnIds = returnCodeMapper.selectList(new LambdaQueryWrapper<SaleReturnCode>()
                    .select(SaleReturnCode::getReturnId)
                    .like(SaleReturnCode::getUniqueValue, filter.getCodeValue().trim()))
                .stream().map(SaleReturnCode::getReturnId).distinct().toList();
            if (returnIds.isEmpty()) {
                return null;
            }
            wrapper.in(SaleReturnOrder::getId, returnIds);
        }
        if (filter.getStaffId() != null || StringUtils.isNotBlank(filter.getRewardOutcome())) {
            List<Long> returnIds = cycleMapper.selectList(new LambdaQueryWrapper<QrcodeCodeCycle>()
                    .select(QrcodeCodeCycle::getReturnId)
                    .isNotNull(QrcodeCodeCycle::getReturnId)
                    .eq(filter.getStaffId() != null, QrcodeCodeCycle::getReportSalespersonId, filter.getStaffId())
                    .eq(StringUtils.isNotBlank(filter.getRewardOutcome()),
                        QrcodeCodeCycle::getRewardOutcome, filter.getRewardOutcome()))
                .stream().map(QrcodeCodeCycle::getReturnId).distinct().toList();
            if (returnIds.isEmpty()) {
                return null;
            }
            wrapper.in(SaleReturnOrder::getId, returnIds);
        }
        return wrapper;
    }

    private List<AfterSaleOrderView> enrich(List<SaleReturnOrder> returnOrders) {
        if (returnOrders.isEmpty()) {
            return List.of();
        }
        List<Long> returnIds = returnOrders.stream().map(SaleReturnOrder::getId).toList();
        List<Long> orderIds = returnOrders.stream().map(SaleReturnOrder::getOrderId).distinct().toList();
        Map<Long, SaleOrder> orders = orderMapper.selectBatchIds(orderIds).stream()
            .collect(Collectors.toMap(SaleOrder::getId, order -> order));
        Set<Long> merchantIds = orders.values().stream().map(SaleOrder::getMerchantId)
            .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Set<Long> storeIds = orders.values().stream().map(SaleOrder::getStoreId)
            .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Merchant> merchants = merchantIds.isEmpty() ? Map.of()
            : merchantMapper.selectBatchIds(merchantIds).stream()
                .collect(Collectors.toMap(Merchant::getId, merchant -> merchant));
        Map<Long, Store> stores = storeIds.isEmpty() ? Map.of()
            : storeMapper.selectBatchIds(storeIds).stream()
                .collect(Collectors.toMap(Store::getId, store -> store));
        List<SaleReturnItem> returnItems = returnItemMapper.selectList(new LambdaQueryWrapper<SaleReturnItem>()
            .in(SaleReturnItem::getReturnId, returnIds)
            .orderByAsc(SaleReturnItem::getId));
        Map<Long, List<SaleReturnItem>> itemsByReturn = returnItems.stream()
            .collect(Collectors.groupingBy(SaleReturnItem::getReturnId));
        Map<Long, List<AfterSaleCodeView>> codeViews = loadCodeViews(returnOrders, orders, merchants, stores);

        List<AfterSaleOrderView> result = new ArrayList<>();
        for (SaleReturnOrder returnOrder : returnOrders) {
            SaleOrder order = orders.get(returnOrder.getOrderId());
            AfterSaleOrderView view = new AfterSaleOrderView();
            view.setId(returnOrder.getId());
            view.setOrderId(returnOrder.getOrderId());
            view.setReturnNo(returnOrder.getReturnNo());
            view.setOrderNo(order == null ? "" : order.getOrderNo());
            view.setMerchantId(order == null ? null : order.getMerchantId());
            view.setStoreId(order == null ? null : order.getStoreId());
            Merchant merchant = order == null ? null : merchants.get(order.getMerchantId());
            Store store = order == null ? null : stores.get(order.getStoreId());
            view.setMerchantName(order != null && order.getMerchantId() == null
                ? "企业直营" : merchant == null ? "" : merchant.getName());
            view.setStoreName(store == null ? "" : store.getName());
            view.setBusinessChannel(order == null ? null : order.getBusinessChannel());
            view.setOperatorName(returnOrder.getOperatorName());
            view.setType(returnOrder.getType());
            view.setTotalQty(returnOrder.getTotalQty());
            view.setTotalAmount(returnOrder.getTotalAmount());
            view.setReason(returnOrder.getReason());
            view.setCreateTime(returnOrder.getCreateTime());
            List<AfterSaleCodeView> codes = codeViews.getOrDefault(returnOrder.getId(), List.of());
            view.setCodeCount(codes.size());
            boolean legacy = codes.isEmpty();
            view.setLegacyQuantity(legacy);
            if (legacy) {
                codes = legacyViews(returnOrder, view, itemsByReturn.getOrDefault(returnOrder.getId(), List.of()));
            }
            view.setCodes(codes);
            result.add(view);
        }
        return result;
    }

    private Map<Long, List<AfterSaleCodeView>> loadCodeViews(
        List<SaleReturnOrder> returnOrders, Map<Long, SaleOrder> orders,
        Map<Long, Merchant> merchants, Map<Long, Store> stores) {
        List<Long> returnIds = returnOrders.stream().map(SaleReturnOrder::getId).toList();
        List<SaleReturnCode> rows = returnCodeMapper.selectList(new LambdaQueryWrapper<SaleReturnCode>()
            .in(SaleReturnCode::getReturnId, returnIds)
            .orderByAsc(SaleReturnCode::getId));
        if (rows.isEmpty()) {
            return Map.of();
        }
        Map<Long, SaleReturnOrder> returnOrderMap = returnOrders.stream()
            .collect(Collectors.toMap(SaleReturnOrder::getId, row -> row));
        List<Long> returnItemIds = rows.stream().map(SaleReturnCode::getReturnItemId).distinct().toList();
        Map<Long, SaleReturnItem> items = returnItemMapper.selectBatchIds(returnItemIds).stream()
            .collect(Collectors.toMap(SaleReturnItem::getId, item -> item));
        List<Long> cycleIds = rows.stream().map(SaleReturnCode::getCycleId).distinct().toList();
        Map<Long, QrcodeCodeCycle> cycles = cycleMapper.selectBatchIds(cycleIds).stream()
            .collect(Collectors.toMap(QrcodeCodeCycle::getId, cycle -> cycle));
        List<QrcodePaymentOrder> payments = paymentMapper.selectList(new LambdaQueryWrapper<QrcodePaymentOrder>()
            .in(QrcodePaymentOrder::getCycleId, cycleIds)
            .orderByDesc(QrcodePaymentOrder::getId));
        Map<Long, QrcodePaymentOrder> paymentByCycle = new LinkedHashMap<>();
        for (QrcodePaymentOrder payment : payments) {
            paymentByCycle.putIfAbsent(payment.getCycleId(), payment);
        }
        Set<Long> staffIds = cycles.values().stream().map(QrcodeCodeCycle::getReportSalespersonId)
            .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Salesperson> staff = staffIds.isEmpty() ? Map.of()
            : salespersonMapper.selectBatchIds(staffIds).stream()
                .collect(Collectors.toMap(Salesperson::getId, person -> person));
        List<Long> codeIds = rows.stream().map(SaleReturnCode::getCodeId).distinct().toList();
        Map<Long, QrcodeUniqueCode> codes = codeMapper.selectBatchIds(codeIds).stream()
            .collect(Collectors.toMap(QrcodeUniqueCode::getId, code -> code));

        Map<Long, List<AfterSaleCodeView>> result = new HashMap<>();
        for (SaleReturnCode row : rows) {
            SaleReturnOrder returnOrder = returnOrderMap.get(row.getReturnId());
            SaleOrder order = orders.get(row.getOrderId());
            SaleReturnItem item = items.get(row.getReturnItemId());
            QrcodeCodeCycle cycle = cycles.get(row.getCycleId());
            QrcodePaymentOrder payment = paymentByCycle.get(row.getCycleId());
            QrcodeUniqueCode code = codes.get(row.getCodeId());
            AfterSaleCodeView view = new AfterSaleCodeView();
            view.setReturnId(row.getReturnId());
            view.setReturnItemId(row.getReturnItemId());
            view.setOrderId(row.getOrderId());
            view.setOrderItemId(row.getOrderItemId());
            view.setCodeId(row.getCodeId());
            view.setCycleId(row.getCycleId());
            view.setQty(1);
            view.setUniqueValue(row.getUniqueValue());
            view.setReturnNo(returnOrder == null ? "" : returnOrder.getReturnNo());
            view.setOrderNo(order == null ? "" : order.getOrderNo());
            Merchant merchant = order == null ? null : merchants.get(order.getMerchantId());
            Store store = order == null ? null : stores.get(order.getStoreId());
            view.setMerchantName(merchant == null ? "" : merchant.getName());
            view.setStoreName(store == null ? "" : store.getName());
            if (item != null) {
                view.setProductCode(item.getProductCode());
                view.setProductName(item.getProductName());
                view.setColorName(item.getColorName());
                view.setSizeName(item.getSizeName());
            }
            if (cycle != null) {
                view.setCycleNo(cycle.getCycleNo());
                view.setReportSalespersonId(cycle.getReportSalespersonId());
                Salesperson person = staff.get(cycle.getReportSalespersonId());
                view.setReportSalespersonName(person == null ? "" : person.getName());
                view.setCycleStatus(cycle.getStatus());
                view.setRewardOutcome(cycle.getRewardOutcome());
                view.setReportTime(cycle.getReportTime());
                view.setReturnTime(cycle.getReturnTime());
            }
            if (payment != null) {
                view.setPaymentStatus(payment.getStatus());
                view.setPaymentOrderNo(payment.getMchBillNo());
                view.setPaymentSuccessTime(payment.getSuccessTime());
            }
            view.setReactivatable(code != null
                && QrcodeUniqueCode.STATUS_CLAIMED.equals(code.getStatus())
                && "1".equals(code.getReturnFlag()));
            view.setLegacyQuantity(false);
            result.computeIfAbsent(row.getReturnId(), key -> new ArrayList<>()).add(view);
        }
        return result;
    }

    private List<AfterSaleCodeView> legacyViews(SaleReturnOrder returnOrder, AfterSaleOrderView order,
                                                List<SaleReturnItem> items) {
        List<AfterSaleCodeView> result = new ArrayList<>();
        for (SaleReturnItem item : items) {
            AfterSaleCodeView view = new AfterSaleCodeView();
            view.setReturnId(returnOrder.getId());
            view.setReturnItemId(item.getId());
            view.setOrderId(returnOrder.getOrderId());
            view.setOrderItemId(item.getOrderItemId());
            view.setQty(item.getQty());
            view.setReturnNo(returnOrder.getReturnNo());
            view.setOrderNo(order.getOrderNo());
            view.setMerchantName(order.getMerchantName());
            view.setStoreName(order.getStoreName());
            view.setProductCode(item.getProductCode());
            view.setProductName(item.getProductName());
            view.setColorName(item.getColorName());
            view.setSizeName(item.getSizeName());
            view.setReturnTime(returnOrder.getCreateTime());
            view.setLegacyQuantity(true);
            result.add(view);
        }
        return result;
    }

    private TableDataInfo<AfterSaleOrderView> emptyPage(PageQuery pageQuery) {
        Page<AfterSaleOrderView> page = pageQuery.build();
        page.setTotal(0);
        page.setRecords(List.of());
        return TableDataInfo.build(page);
    }
}
