package org.dromara.fawrs.sales.service;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.dto.SaleReturnBody;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 退货装配（可单测）：可退数量校验、退货行计算、原单状态机流转
 * 状态机：submitted → partial_returned（任一退货）/ voided（整单作废）；voided 终态
 */
public class SaleReturnAssembler {

    public static final String TYPE_PARTIAL = "partial";
    public static final String TYPE_VOID = "void";

    /**
     * 一条退货行：原明细 + 本次退数量
     */
    public record ReturnLine(SaleOrderItem item, int qty) {
        public BigDecimal amount() {
            return item.getUnitPrice().multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
        }
    }

    /**
     * 退货计划：类型 + 退货行 + 合计 + 原单新状态
     */
    public record ReturnPlan(String type, List<ReturnLine> lines, int totalQty, BigDecimal totalAmount,
                             String newOrderStatus) {
    }

    /**
     * 计算退货计划（不落库；校验失败抛 ServiceException）
     */
    public static ReturnPlan buildPlan(SaleOrder order, List<SaleOrderItem> orderItems,
                                       String type, List<SaleReturnBody.ItemInput> requested) {
        if (!"submitted".equals(order.getStatus()) && !"partial_returned".equals(order.getStatus())) {
            throw new ServiceException("当前单据状态不可退货：" + order.getStatus());
        }
        List<ReturnLine> lines;
        String newStatus;
        if (TYPE_VOID.equals(type)) {
            lines = new ArrayList<>();
            for (SaleOrderItem item : orderItems) {
                int remaining = remainingOf(item);
                if (remaining > 0) {
                    lines.add(new ReturnLine(item, remaining));
                }
            }
            if (lines.isEmpty()) {
                throw new ServiceException("该单已全部退货，无需作废");
            }
            newStatus = "voided";
        } else if (TYPE_PARTIAL.equals(type)) {
            if (requested == null || requested.isEmpty()) {
                throw new ServiceException("部分退货必须选择明细");
            }
            Map<Long, SaleOrderItem> byId = new LinkedHashMap<>();
            for (SaleOrderItem item : orderItems) {
                byId.put(item.getId(), item);
            }
            Map<Long, Integer> mergedQty = new LinkedHashMap<>();
            for (SaleReturnBody.ItemInput req : requested) {
                SaleOrderItem item = byId.get(req.getOrderItemId());
                if (item == null) {
                    throw new ServiceException("退货明细不属于该单据：" + req.getOrderItemId());
                }
                int qty = req.getQty() == null ? 0 : req.getQty();
                if (qty <= 0) {
                    throw new ServiceException("退货数量必须大于 0");
                }
                int remaining = remainingOf(item);
                int already = mergedQty.getOrDefault(req.getOrderItemId(), 0);
                if (already + qty > remaining) {
                    throw new ServiceException("[" + item.getProductName() + " " + item.getColorName() + "/" + item.getSizeName()
                        + "] 可退数量不足：可退 " + remaining + " 件");
                }
                mergedQty.put(req.getOrderItemId(), already + qty);
            }
            lines = mergedQty.entrySet().stream()
                .map(entry -> new ReturnLine(byId.get(entry.getKey()), entry.getValue()))
                .toList();
            newStatus = "partial_returned";
        } else {
            throw new ServiceException("退货类型不正确：" + type);
        }
        int totalQty = lines.stream().mapToInt(ReturnLine::qty).sum();
        BigDecimal totalAmount = lines.stream()
            .map(ReturnLine::amount)
            .reduce(BigDecimal.ZERO, BigDecimal::add)
            .setScale(2, RoundingMode.HALF_UP);
        return new ReturnPlan(type, lines, totalQty, totalAmount, newStatus);
    }

    /**
     * 明细可退数量 = 原数量 − 已退数量
     */
    public static int remainingOf(SaleOrderItem item) {
        return item.getQty() - (item.getReturnedQty() == null ? 0 : item.getReturnedQty());
    }
}
