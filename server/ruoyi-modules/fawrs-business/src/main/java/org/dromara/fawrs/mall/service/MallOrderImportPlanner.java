package org.dromara.fawrs.mall.service;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class MallOrderImportPlanner {

    public Result plan(List<InputRow> rows) {
        Map<String, List<AcceptedRow>> grouped = new LinkedHashMap<>();
        List<SkippedRow> skipped = new ArrayList<>();
        for (InputRow row : rows) {
            if (row.skuId() != null) {
                grouped.computeIfAbsent(row.externalOrderNo(), key -> new ArrayList<>())
                    .add(new AcceptedRow(row.rowNo(), row.skuId(), row.barcode(), row.qty()));
            } else {
                String reason = row.skipReason() == null || row.skipReason().isBlank()
                    ? "FA 无此商品/SKU" : row.skipReason();
                skipped.add(new SkippedRow(row.rowNo(), row.externalOrderNo(), reason));
            }
        }

        Map<String, OrderPlan> orders = new LinkedHashMap<>();
        grouped.forEach((orderNo, acceptedRows) ->
            orders.put(orderNo, new OrderPlan(orderNo, List.copyOf(acceptedRows))));
        return new Result(Map.copyOf(orders), List.copyOf(skipped));
    }

    public record InputRow(int rowNo, String externalOrderNo, Long skuId,
                           String barcode, int qty, String skipReason) {
    }

    public record AcceptedRow(int rowNo, Long skuId, String barcode, int qty) {
    }

    public record SkippedRow(int rowNo, String externalOrderNo, String reason) {
    }

    public record OrderPlan(String externalOrderNo, List<AcceptedRow> accepted) {
    }

    public record Result(Map<String, OrderPlan> orders, List<SkippedRow> skipped) {
    }
}
