package org.dromara.fawrs.screen;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class ScreenSeries {

    private static final List<String> CHANNELS = List.of("STORE", "WAREHOUSE", "MALL");

    private ScreenSeries() {
    }

    static Map<String, Object> kpi(Map<String, Object> row) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("orderCount", longValue(row == null ? null : row.get("orderCount")));
        result.put("netQty", longValue(row == null ? null : row.get("netQty")));
        result.put("totalAmount", amount(row == null ? null : row.get("totalAmount")));
        return result;
    }

    static List<Map<String, Object>> sourceAgg(List<Map<String, Object>> rows) {
        Map<String, Map<String, Object>> byChannel = new LinkedHashMap<>();
        for (String channel : CHANNELS) {
            byChannel.put(channel, sourceRow(channel, Map.of()));
        }
        for (Map<String, Object> row : rows) {
            String channel = String.valueOf(row.get("channel"));
            if (byChannel.containsKey(channel)) {
                byChannel.put(channel, sourceRow(channel, row));
            }
        }
        return new ArrayList<>(byChannel.values());
    }

    static List<Map<String, Object>> trend7d(LocalDate today, List<Map<String, Object>> rows) {
        Map<String, Map<String, Object>> byDate = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            Object value = row.get("bizDate");
            String date = value == null ? "" : value.toString().substring(0, 10);
            byDate.put(date, trendRow(date, row));
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (int offset = 6; offset >= 0; offset--) {
            String date = today.minusDays(offset).toString();
            result.add(byDate.getOrDefault(date, trendRow(date, Map.of())));
        }
        return result;
    }

    private static Map<String, Object> sourceRow(String channel, Map<String, Object> row) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("channel", channel);
        result.put("orderCount", longValue(row.get("orderCount")));
        result.put("netQty", longValue(row.get("netQty")));
        result.put("totalAmount", amount(row.get("totalAmount")));
        return result;
    }

    private static Map<String, Object> trendRow(String date, Map<String, Object> row) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("bizDate", date);
        result.put("orderCount", longValue(row.get("orderCount")));
        result.put("netQty", longValue(row.get("netQty")));
        result.put("totalAmount", amount(row.get("totalAmount")));
        return result;
    }

    private static long longValue(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    private static String amount(Object value) {
        if (value == null) {
            return "0.00";
        }
        return new BigDecimal(value.toString()).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
