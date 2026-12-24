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
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.qrcode.service.QrcodeReportService;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.domain.SaleReturnItem;
import org.dromara.fawrs.sales.domain.SaleReturnOrder;
import org.dromara.fawrs.sales.dto.SaleReturnBody;
import org.dromara.fawrs.sales.mapper.SaleOrderItemMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnItemMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnOrderMapper;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
    private final QrcodeReportService qrcodeReportService;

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
        if (!order.getStoreId().equals(user.getStoreId())) {
            throw new ServiceException("无权操作该单据", 403);
        }
        List<SaleOrderItem> orderItems = saleOrderItemMapper.selectList(new LambdaQueryWrapper<SaleOrderItem>()
            .eq(SaleOrderItem::getOrderId, order.getId()).orderByAsc(SaleOrderItem::getId));

        // 3) 退货计划（可退数量校验 + 状态机）
        SaleReturnAssembler.ReturnPlan plan = SaleReturnAssembler.buildPlan(order, orderItems, body.getType(), body.getItems());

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
        returnOrder.setErpSyncStatus("none");
        returnOrder.setCreateTime(LocalDateTime.now());
        saleReturnOrderMapper.insert(returnOrder);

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

            // 并发守卫：returned_qty 增加后不得超过原数量
            int updated = saleOrderItemMapper.update(null, new LambdaUpdateWrapper<SaleOrderItem>()
                .eq(SaleOrderItem::getId, source.getId())
                .setSql("returned_qty = returned_qty + " + line.qty())
                .le(SaleOrderItem::getReturnedQty, source.getQty() - line.qty()));
            if (updated == 0) {
                throw new ServiceException("[" + source.getProductName() + "] 可退数量不足（并发退货），请刷新后重试");
            }
        }

        // 4.5) 活码回滚：涉及明细的已上报码翻回「未上报」（已领奖码不动；同事务）
        qrcodeReportService.rollback(user.getTenantId(), returnOrder.getReturnNo(), plan.lines());

        // 5) 原单状态与已退件数回落
        saleOrderMapper.update(null, new LambdaUpdateWrapper<SaleOrder>()
            .eq(SaleOrder::getId, order.getId())
            .set(SaleOrder::getStatus, plan.newOrderStatus())
            .set(SaleOrder::getUpdateTime, LocalDateTime.now())
            .setSql("returned_qty = returned_qty + " + plan.totalQty()));

        // 5.5) 退回件数额度（幂等：return:{returnId}；同事务）
        billingService.charge(user.getTenantId(), "return:" + returnOrder.getId(), BillingFlow.BIZ_RETURN,
            returnOrder.getReturnNo(), plan.totalQty(), null, "退货退回");

        // 6) ERP 异步推送退货单（事务提交后执行，不阻塞门店业务）
        erpPushService.pushReturnOrderAfterCommit(returnOrder.getId());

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
