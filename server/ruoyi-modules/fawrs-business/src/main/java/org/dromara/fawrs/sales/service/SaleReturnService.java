package org.dromara.fawrs.sales.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.dromara.fawrs.billing.domain.BillingFlow;
import org.dromara.fawrs.billing.service.BillingService;
import org.dromara.fawrs.subscription.TenantSubscriptionService;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.org.service.WarehouseAccessService;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeCodeCycleMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.service.QrcodeReturnService;
import org.dromara.fawrs.notify.event.SaleReturnedEvent;
import org.dromara.fawrs.qrcode.service.QrcodeReportService;
import org.dromara.fawrs.qrcode.service.QrcodeSignService;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.domain.SaleOrderQrcode;
import org.dromara.fawrs.sales.domain.SaleReturnItem;
import org.dromara.fawrs.sales.domain.SaleReturnOrder;
import org.dromara.fawrs.sales.dto.SaleReturnBody;
import org.dromara.fawrs.sales.dto.SaleReturnScanBody;
import org.dromara.fawrs.sales.mapper.SaleOrderItemMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderQrcodeMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnItemMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnOrderMapper;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 退货/作废服务（幂等、可退数量校验、状态机、计费退回预留位、ERP 异步推送）
 */
@Service
@RequiredArgsConstructor
public class SaleReturnService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter NO_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final SaleReturnOrderMapper saleReturnOrderMapper;
    private final SaleReturnItemMapper saleReturnItemMapper;
    private final SaleOrderMapper saleOrderMapper;
    private final UserScopeService userScopeService;
    private final SaleOrderItemMapper saleOrderItemMapper;
    private final ErpPushService erpPushService;
    private final BillingService billingService;
    private final TenantSubscriptionService tenantSubscriptionService;
    private final QrcodeReportService qrcodeReportService;
    private final SaleOrderQrcodeMapper orderQrcodeMapper;
    private final QrcodeCodeCycleMapper cycleMapper;
    private final QrcodeUniqueCodeMapper codeMapper;
    private final QrcodeReturnService qrcodeReturnService;
    private final QrcodeSignService signService;
    private final WarehouseAccessService warehouseAccess;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 退货/作废提交（store/staff 身份；幂等：同 requestId 返回原退货单）
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> submitReturn(StoreLoginUser user, SaleReturnBody body) {
        // 1) 幂等：先查
        SaleReturnOrder exist = saleReturnOrderMapper.selectOne(new LambdaQueryWrapper<SaleReturnOrder>()
            .eq(SaleReturnOrder::getTenantId, user.getTenantId())
            .eq(SaleReturnOrder::getRequestId, body.getRequestId()));
        if (exist != null) {
            return buildResult(exist, true);
        }

        // 2) 原单与数据域校验（store/staff 限本店）
        SaleOrder order = saleOrderMapper.selectById(body.getOrderId());
        if (order == null) {
            throw new ServiceException("原销售单不存在", 404);
        }
        if (StoreIdentities.EMPLOYEE.equals(user.getIdentity())) {
            warehouseAccess.requireOrderWarehouse(user, order, body.getWarehouseId());
        } else if (!java.util.Objects.equals(order.getStoreId(), user.getStoreId())) {
            throw new ServiceException("无权操作该单据", 403);
        }
        List<SaleOrderItem> orderItems = saleOrderItemMapper.selectList(new LambdaQueryWrapper<SaleOrderItem>()
            .eq(SaleOrderItem::getOrderId, order.getId()).orderByAsc(SaleOrderItem::getId));

        // 3) 退货计划（可退数量校验 + 状态机）
        SaleReturnAssembler.ReturnPlan plan = SaleReturnAssembler.buildPlan(order, orderItems, body.getType(), body.getItems());
        CodeContext codeContext = loadCodeContext(order.getId());
        List<SaleReturnCodePlanner.Selection> codeSelections = SaleReturnCodePlanner.plan(
            plan.type(), body.getItems(), codeContext.refs(), codeContext.managedItemIds(), codeContext.legacyOrder());
        if (SaleReturnAssembler.TYPE_VOID.equals(plan.type())) {
            codeSelections = normalizeVoidSelections(plan, codeContext, codeSelections);
        }

        // 4) 生成退货单 + 明细
        SaleReturnOrder returnOrder = new SaleReturnOrder();
        returnOrder.setTenantId(user.getTenantId());
        returnOrder.setOrderId(order.getId());
        returnOrder.setReturnNo(nextReturnNo());
        returnOrder.setRequestId(body.getRequestId());
        returnOrder.setType(plan.type());
        returnOrder.setTotalQty(plan.totalQty());
        returnOrder.setTotalAmount(plan.totalAmount());
        returnOrder.setReason(body.getReason());
        returnOrder.setOperatorType(user.getIdentity());
        returnOrder.setOperatorId(StoreIdentities.STAFF.equals(user.getIdentity())
            ? user.getSalespersonId() : user.getUserId());
        returnOrder.setOperatorName(user.getDisplayName());
        returnOrder.setErpSyncStatus("none");
        returnOrder.setCreateTime(LocalDateTime.now());
        saleReturnOrderMapper.insert(returnOrder);

        Map<Long, Long> returnItemIdByOrderItem = new HashMap<>();
        for (SaleReturnAssembler.ReturnLine line : plan.lines()) {
            SaleOrderItem source = line.item();
            SaleReturnItem item = new SaleReturnItem();
            item.setTenantId(user.getTenantId());
            item.setReturnId(returnOrder.getId());
            item.setOrderItemId(source.getId());
            item.setSkuId(source.getSkuId());
            item.setBarcode(source.getBarcode());
            item.setProductCode(source.getProductCode());
            item.setProductName(source.getProductName());
            item.setColorName(source.getColorName());
            item.setSizeName(source.getSizeName());
            item.setQty(line.qty());
            item.setAmount(line.amount());
            saleReturnItemMapper.insert(item);
            returnItemIdByOrderItem.put(source.getId(), item.getId());

            // 并发守卫：returned_qty 增加后不得超过原数量
            int updated = saleOrderItemMapper.update(null, new LambdaUpdateWrapper<SaleOrderItem>()
                .eq(SaleOrderItem::getId, source.getId())
                .setSql("returned_qty = returned_qty + " + line.qty())
                .le(SaleOrderItem::getReturnedQty, source.getQty() - line.qty()));
            if (updated == 0) {
                throw new ServiceException("[" + source.getProductName() + "] 可退数量不足（并发退货），请刷新后重试");
            }
        }

        // 4.5) 新订单按具体码归档；仅历史无精确码订单走数量 FIFO 兼容分支。
        if (!codeSelections.isEmpty()) {
            qrcodeReturnService.apply(order, returnOrder, returnItemIdByOrderItem, codeSelections, LocalDateTime.now());
        } else if (codeContext.legacyOrder() && codeContext.hasLinks()) {
            qrcodeReportService.rollback(user.getTenantId(), returnOrder.getReturnNo(), plan.lines());
        }

        if (eventPublisher != null) {
            eventPublisher.publishEvent(new SaleReturnedEvent(user.getTenantId(),
                returnOrder.getId(), returnOrder.getReturnNo(), order.getId(),
                order.getOrderNo(), plan.totalQty()));
        }

        // 5) 原单状态与已退件数回落
        saleOrderMapper.update(null, new LambdaUpdateWrapper<SaleOrder>()
            .eq(SaleOrder::getId, order.getId())
            .set(SaleOrder::getStatus, plan.newOrderStatus())
            .set(SaleOrder::getUpdateTime, LocalDateTime.now())
            .setSql("returned_qty = returned_qty + " + plan.totalQty()));

        // 5.5) 退回件数额度（幂等：return:{returnId}；同事务）
        if (tenantSubscriptionService.isItemBilling(user.getTenantId())) {
            billingService.charge(user.getTenantId(), "return:" + returnOrder.getId(), BillingFlow.BIZ_RETURN,
                returnOrder.getReturnNo(), plan.totalQty(), null, "退货退回");
        }

        // 6) ERP 异步推送退货单（事务提交后执行，不阻塞门店业务）
        if (!"WAREHOUSE".equals(order.getBusinessChannel())) {
            erpPushService.pushReturnOrderAfterCommit(returnOrder.getId());
        }

        return buildResult(returnOrder, false);
    }

    /**
     * 批发商后台：退货单分页
     */
    public TableDataInfo<SaleReturnOrder> pageForAdmin(Long orderId, String type, PageQuery pageQuery) {
        UserScope scope = userScopeService.current();
        LambdaQueryWrapper<SaleReturnOrder> wrapper = new LambdaQueryWrapper<SaleReturnOrder>()
            .eq(orderId != null, SaleReturnOrder::getOrderId, orderId)
            .eq(org.dromara.common.core.utils.StringUtils.isNotBlank(type), SaleReturnOrder::getType, type)
            .orderByDesc(SaleReturnOrder::getId);
        if (!scope.all()) {
            // 退货单无商家/门店列，按所属销售单归属过滤
            wrapper.inSql(SaleReturnOrder::getOrderId,
                "select id from sale_order where " + userScopeService.storeScopeSql(scope, "merchant_id", "store_id"));
        }
        Page<SaleReturnOrder> page = saleReturnOrderMapper.selectPage(pageQuery.build(), wrapper);
        return TableDataInfo.build(page);
    }

    /**
     * 退货单详情（含明细与原单号）
     */
    public Map<String, Object> detail(Long returnId) {
        SaleReturnOrder returnOrder = saleReturnOrderMapper.selectById(returnId);
        if (returnOrder == null) {
            throw new ServiceException("退货单不存在", 404);
        }
        SaleOrder srcOrder = saleOrderMapper.selectById(returnOrder.getOrderId());
        if (srcOrder != null) {
            userScopeService.checkStoreVisible(userScopeService.current(), srcOrder.getMerchantId(), srcOrder.getStoreId());
        }
        List<SaleReturnItem> items = saleReturnItemMapper.selectList(new LambdaQueryWrapper<SaleReturnItem>()
            .eq(SaleReturnItem::getReturnId, returnId).orderByAsc(SaleReturnItem::getId));
        SaleOrder order = saleOrderMapper.selectById(returnOrder.getOrderId());
        Map<String, Object> result = new HashMap<>();
        result.put("returnOrder", returnOrder);
        result.put("items", items);
        result.put("orderNo", order == null ? "" : order.getOrderNo());
        return result;
    }

    /**
     * 门店退货扫码：只校验并回显本单当前可退码，不改变状态。
     */
    public Map<String, Object> scanReturnCode(StoreLoginUser user, SaleReturnScanBody body) {
        SaleOrder order = saleOrderMapper.selectById(body.getOrderId());
        if (order == null) {
            throw new ServiceException("原销售单不存在", 404);
        }
        if (!java.util.Objects.equals(order.getStoreId(), user.getStoreId())) {
            throw new ServiceException("无权操作该单据", 403);
        }
        String raw = body.getContent() == null ? "" : body.getContent().trim();
        if (raw.isEmpty()) {
            throw new ServiceException("扫码内容不能为空");
        }
        boolean signedUrl = raw.contains("c=") || raw.contains("s=");
        String value = signedUrl ? decode(queryParam(raw, "c")) : raw;
        String sign = signedUrl ? decode(queryParam(raw, "s")) : null;
        if (signedUrl && (value == null || sign == null)) {
            throw new ServiceException("溯源码链接参数不完整");
        }
        QrcodeUniqueCode code = codeMapper.selectOne(new LambdaQueryWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getUniqueValue, value));
        if (code == null) {
            throw new ServiceException("溯源码不存在：" + value);
        }
        if (signedUrl && !signService.verify(user.getTenantId(), value, code.getActivityId(), sign)) {
            throw new ServiceException("溯源码验签失败，谨防假冒");
        }
        QrcodeCodeCycle cycle = cycleMapper.selectOne(new LambdaQueryWrapper<QrcodeCodeCycle>()
            .eq(QrcodeCodeCycle::getOrderId, order.getId())
            .eq(QrcodeCodeCycle::getCodeId, code.getId())
            .orderByDesc(QrcodeCodeCycle::getId)
            .last("limit 1"));
        if (cycle == null || QrcodeCodeCycle.STATUS_RETURNED.equals(cycle.getStatus())
            || !cycle.getId().equals(code.getCurrentCycleId())) {
            throw new ServiceException("该溯源码不属于本单当前可退范围，或已经退货");
        }
        SaleOrderItem item = saleOrderItemMapper.selectById(cycle.getOrderItemId());
        if (item == null || !order.getId().equals(item.getOrderId())) {
            throw new ServiceException("溯源码对应的销售明细不存在");
        }
        Map<String, Object> result = new HashMap<>();
        result.put("codeId", code.getId());
        result.put("cycleId", cycle.getId());
        result.put("orderItemId", item.getId());
        result.put("uniqueValue", code.getUniqueValue());
        result.put("productName", item.getProductName());
        result.put("colorName", item.getColorName());
        result.put("sizeName", item.getSizeName());
        return result;
    }

    private CodeContext loadCodeContext(Long orderId) {
        List<SaleOrderQrcode> links = orderQrcodeMapper.selectList(new LambdaQueryWrapper<SaleOrderQrcode>()
            .eq(SaleOrderQrcode::getOrderId, orderId)
            .orderByAsc(SaleOrderQrcode::getId));
        Map<Long, SaleOrderQrcode> linkById = new LinkedHashMap<>();
        Set<Long> managedItemIds = new HashSet<>();
        for (SaleOrderQrcode link : links) {
            linkById.put(link.getId(), link);
            managedItemIds.add(link.getItemId());
        }
        List<QrcodeCodeCycle> cycles = cycleMapper.selectList(new LambdaQueryWrapper<QrcodeCodeCycle>()
            .eq(QrcodeCodeCycle::getOrderId, orderId)
            .orderByAsc(QrcodeCodeCycle::getId));
        List<SaleReturnCodePlanner.CodeRef> refs = new ArrayList<>();
        boolean allBaseline = !cycles.isEmpty();
        for (QrcodeCodeCycle cycle : cycles) {
            if (!QrcodeCodeCycle.BASELINE_YES.equals(cycle.getBaselineFlag())) {
                allBaseline = false;
            }
            if (QrcodeCodeCycle.STATUS_RETURNED.equals(cycle.getStatus())) {
                continue;
            }
            SaleOrderQrcode link = linkById.get(cycle.getOrderQrcodeId());
            if (link != null) {
                refs.add(new SaleReturnCodePlanner.CodeRef(cycle.getOrderItemId(), cycle.getCodeId(),
                    cycle.getId(), link.getUniqueValue()));
            }
        }
        boolean legacyOrder = !links.isEmpty() && allBaseline;
        return new CodeContext(refs, managedItemIds, legacyOrder, !links.isEmpty());
    }

    private List<SaleReturnCodePlanner.Selection> normalizeVoidSelections(
        SaleReturnAssembler.ReturnPlan plan, CodeContext context,
        List<SaleReturnCodePlanner.Selection> selections) {
        Map<Long, Integer> actualByItem = new HashMap<>();
        for (SaleReturnCodePlanner.Selection selection : selections) {
            actualByItem.merge(selection.orderItemId(), 1, Integer::sum);
        }
        Map<Long, Integer> expectedByItem = new HashMap<>();
        for (SaleReturnAssembler.ReturnLine line : plan.lines()) {
            if (context.managedItemIds().contains(line.item().getId())) {
                expectedByItem.put(line.item().getId(), line.qty());
            }
        }
        boolean exact = actualByItem.equals(expectedByItem);
        if (exact) {
            return selections;
        }
        if (context.legacyOrder()) {
            return List.of();
        }
        throw new ServiceException("整单作废时可退溯源码数量与剩余商品数量不一致，请核对退货记录或联系管理员");
    }

    private String queryParam(String raw, String name) {
        int question = raw.indexOf('?');
        String query = question >= 0 ? raw.substring(question + 1) : raw;
        for (String pair : query.split("&")) {
            int equal = pair.indexOf('=');
            if (equal > 0 && name.equals(pair.substring(0, equal))) {
                return pair.substring(equal + 1);
            }
        }
        return null;
    }

    private String decode(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            throw new ServiceException("溯源码链接参数无效");
        }
    }

    private record CodeContext(List<SaleReturnCodePlanner.CodeRef> refs, Set<Long> managedItemIds,
                               boolean legacyOrder, boolean hasLinks) {
    }

    private Map<String, Object> buildResult(SaleReturnOrder returnOrder, boolean duplicated) {
        Map<String, Object> result = new HashMap<>();
        result.put("returnId", returnOrder.getId());
        result.put("returnNo", returnOrder.getReturnNo());
        result.put("type", returnOrder.getType());
        result.put("totalQty", returnOrder.getTotalQty());
        result.put("totalAmount", returnOrder.getTotalAmount());
        result.put("duplicated", duplicated);
        return result;
    }

    private String nextReturnNo() {
        return "RT" + LocalDateTime.now().format(NO_TIME) + (100 + RANDOM.nextInt(900));
    }
}
