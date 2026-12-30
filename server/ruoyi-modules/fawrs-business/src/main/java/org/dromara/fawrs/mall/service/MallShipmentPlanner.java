package org.dromara.fawrs.mall.service;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class MallShipmentPlanner {

    public Plan plan(List<OrderItem> orderItems, List<ScanSku> scans,
                     boolean override, String overrideReason) {
        if (override && StringUtils.isBlank(overrideReason)) {
            throw new ServiceException("异常发货必须填写原因");
        }

        Map<Long, List<OrderItem>> orderLinesBySku = new LinkedHashMap<>();
        for (OrderItem item : orderItems) {
            orderLinesBySku.computeIfAbsent(item.skuId(), ignored -> new ArrayList<>()).add(item);
        }

        Map<Long, Integer> addShippedQtyByItem = new LinkedHashMap<>();
        List<ExceptionPlan> exceptions = new ArrayList<>();
        List<String> rejectionMessages = new ArrayList<>();
        Map<Long, Integer> scannedQtyBySku = new LinkedHashMap<>();
        for (ScanSku scan : scans) {
            if (scan.qty() <= 0) {
                throw new ServiceException("发货数量必须大于 0");
            }
            scannedQtyBySku.merge(scan.skuId(), scan.qty(), Integer::sum);
        }

        for (Map.Entry<Long, Integer> entry : scannedQtyBySku.entrySet()) {
            Long skuId = entry.getKey();
            int scannedQty = entry.getValue();
            List<OrderItem> lines = orderLinesBySku.getOrDefault(skuId, List.of());
            if (lines.isEmpty()) {
                exceptions.add(new ExceptionPlan(null, "SKU_NOT_IN_ORDER", null, skuId, scannedQty));
                rejectionMessages.add("订单中不存在的 SKU：" + skuId + "，数量 " + scannedQty);
                continue;
            }

            int remainingQty = lines.stream()
                .mapToInt(line -> Math.max(0, line.orderedQty() - line.shippedQty()))
                .sum();
            int acceptedQty = Math.min(scannedQty, remainingQty);
            int leftQty = acceptedQty;
            for (OrderItem line : lines) {
                if (leftQty <= 0) {
                    break;
                }
                int availableQty = Math.max(0, line.orderedQty() - line.shippedQty());
                int addQty = Math.min(availableQty, leftQty);
                if (addQty > 0) {
                    addShippedQtyByItem.merge(line.itemId(), addQty, Integer::sum);
                    leftQty -= addQty;
                }
            }

            int overQty = scannedQty - acceptedQty;
            if (overQty > 0) {
                Long firstItemId = lines.get(0).itemId();
                exceptions.add(new ExceptionPlan(firstItemId, "OVER_QTY", skuId, skuId, overQty));
                rejectionMessages.add("SKU " + skuId + " 超过订购数量，超出 " + overQty + " 件");
            }
        }

        if (!exceptions.isEmpty() && !override) {
            throw new ServiceException(String.join("；", rejectionMessages) + "。如确需异常发货，请填写原因并授权");
        }
        return new Plan(addShippedQtyByItem, List.copyOf(exceptions));
    }

    public record OrderItem(Long itemId, Long skuId, int orderedQty, int shippedQty) {
    }

    public record ScanSku(Long skuId, int qty) {
    }

    public record ExceptionPlan(Long orderItemId, String exceptionType,
                                Long expectedSkuId, Long actualSkuId, int qty) {
    }

    public record Plan(Map<Long, Integer> addShippedQtyByItem,
                       List<ExceptionPlan> exceptions) {
    }
}
