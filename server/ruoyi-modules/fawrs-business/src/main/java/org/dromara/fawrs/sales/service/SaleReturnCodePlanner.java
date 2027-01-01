package org.dromara.fawrs.sales.service;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.sales.dto.SaleReturnBody;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 退货码选择规划：只负责请求与订单码关系校验，不修改数据库。
 */
public final class SaleReturnCodePlanner {

    public record CodeRef(Long orderItemId, Long codeId, Long cycleId, String uniqueValue) {
    }

    public record Selection(Long orderItemId, Long codeId, Long cycleId, String uniqueValue) {
    }

    private SaleReturnCodePlanner() {
    }

    public static List<Selection> plan(String type, List<SaleReturnBody.ItemInput> requested,
                                       List<CodeRef> orderCodes, Set<Long> codeManagedItemIds,
                                       boolean legacyOrder) {
        List<CodeRef> refs = orderCodes == null ? List.of() : orderCodes;
        if (SaleReturnAssembler.TYPE_VOID.equals(type)) {
            Set<Long> codeIds = new HashSet<>();
            List<Selection> selections = new ArrayList<>();
            for (CodeRef ref : refs) {
                if (!codeIds.add(ref.codeId())) {
                    throw new ServiceException("整单作废时存在重复溯源码，请刷新后重试");
                }
                selections.add(toSelection(ref));
            }
            return selections;
        }
        if (!SaleReturnAssembler.TYPE_PARTIAL.equals(type)) {
            throw new ServiceException("退货类型不正确：" + type);
        }
        List<SaleReturnBody.ItemInput> requests = requested == null ? List.of() : requested;
        boolean anyScanned = requests.stream()
            .anyMatch(req -> req.getTraceCodes() != null && !req.getTraceCodes().isEmpty());
        if (legacyOrder && !anyScanned) {
            return List.of();
        }

        Map<Long, List<CodeRef>> candidatesByItem = new LinkedHashMap<>();
        for (CodeRef ref : refs) {
            candidatesByItem.computeIfAbsent(ref.orderItemId(), key -> new ArrayList<>()).add(ref);
        }
        Map<Long, Integer> qtyByItem = new LinkedHashMap<>();
        Map<Long, List<String>> valuesByItem = new LinkedHashMap<>();
        Set<String> allValues = new HashSet<>();
        for (SaleReturnBody.ItemInput request : requests) {
            Long itemId = request.getOrderItemId();
            int qty = request.getQty() == null ? 0 : request.getQty();
            if (itemId == null || qty <= 0) {
                throw new ServiceException("退货明细和数量不能为空");
            }
            qtyByItem.merge(itemId, qty, Integer::sum);
            List<String> values = valuesByItem.computeIfAbsent(itemId, key -> new ArrayList<>());
            if (request.getTraceCodes() != null) {
                for (String raw : request.getTraceCodes()) {
                    String value = raw == null ? "" : raw.trim();
                    if (value.isEmpty()) {
                        throw new ServiceException("退货溯源码不能为空");
                    }
                    if (!allValues.add(value)) {
                        throw new ServiceException("同一溯源码不能重复退货：" + value);
                    }
                    values.add(value);
                }
            }
        }

        Set<Long> managed = codeManagedItemIds == null ? Set.of() : codeManagedItemIds;
        List<Selection> result = new ArrayList<>();
        for (Map.Entry<Long, Integer> entry : qtyByItem.entrySet()) {
            Long itemId = entry.getKey();
            int qty = entry.getValue();
            List<CodeRef> candidates = candidatesByItem.getOrDefault(itemId, List.of());
            List<String> values = valuesByItem.getOrDefault(itemId, List.of());
            boolean codeManaged = managed.contains(itemId) || !candidates.isEmpty();
            if (codeManaged && values.isEmpty()) {
                throw new ServiceException("请逐枚扫描本次退货的溯源码（明细 " + itemId + "）");
            }
            if (!codeManaged && !values.isEmpty()) {
                throw new ServiceException("该商品不属于本单可退溯源码范围：" + values.get(0));
            }
            if (codeManaged && values.size() != qty) {
                throw new ServiceException("退货码数量(" + values.size() + ")必须与退货数量(" + qty
                    + ")一致（明细 " + itemId + "）");
            }
            Map<String, CodeRef> candidateByValue = new LinkedHashMap<>();
            for (CodeRef candidate : candidates) {
                candidateByValue.put(candidate.uniqueValue(), candidate);
            }
            for (String value : values) {
                CodeRef ref = candidateByValue.get(value);
                if (ref == null) {
                    throw new ServiceException("溯源码不属于该订单明细，或已退货：" + value);
                }
                result.add(toSelection(ref));
            }
        }
        return result;
    }

    private static Selection toSelection(CodeRef ref) {
        return new Selection(ref.orderItemId(), ref.codeId(), ref.cycleId(), ref.uniqueValue());
    }
}
