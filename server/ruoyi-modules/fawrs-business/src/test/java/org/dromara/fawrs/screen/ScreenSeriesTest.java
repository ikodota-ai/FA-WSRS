package org.dromara.fawrs.screen;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

@Tag("dev")
class ScreenSeriesTest {

    @Test
    void kpiUsesStableFieldsAndTwoDigitAmount() {
        Map<String, Object> result = ScreenSeries.kpi(Map.of(
            "orderCount", 3L, "netQty", 8L,
            "totalAmount", new java.math.BigDecimal("12.3")));

        assertEquals(3L, result.get("orderCount"));
        assertEquals(8L, result.get("netQty"));
        assertEquals("12.30", result.get("totalAmount"));
        assertEquals("0.00", ScreenSeries.kpi(null).get("totalAmount"));
    }

    @Test
    void sourceAggAlwaysReturnsThreeChannelsInStableOrder() {
        List<Map<String, Object>> rows = List.of(Map.of(
            "channel", "MALL", "orderCount", 2L,
            "netQty", 5L, "totalAmount", new java.math.BigDecimal("100.00")));

        List<Map<String, Object>> result = ScreenSeries.sourceAgg(rows);

        assertEquals(List.of("STORE", "WAREHOUSE", "MALL"),
            result.stream().map(row -> row.get("channel")).toList());
        assertEquals(0L, result.get(0).get("netQty"));
        assertEquals("0.00", result.get(0).get("totalAmount"));
        assertEquals(5L, result.get(2).get("netQty"));
        assertEquals("100.00", result.get(2).get("totalAmount"));
        assertFalse(result.get(0).containsKey("bizDate"));
    }

    @Test
    void trendFillsMissingDatesAndUsesSevenNaturalDays() {
        LocalDate today = LocalDate.of(2026, 12, 30);
        List<Map<String, Object>> rows = List.of(Map.of(
            "bizDate", LocalDate.of(2026, 12, 30), "orderCount", 1L,
            "netQty", 2L, "totalAmount", new java.math.BigDecimal("398.00")));

        List<Map<String, Object>> result = ScreenSeries.trend7d(today, rows);

        assertEquals(7, result.size());
        assertEquals("2026-12-24", result.get(0).get("bizDate"));
        assertEquals("2026-12-30", result.get(6).get("bizDate"));
        assertEquals(0L, result.get(0).get("netQty"));
        assertEquals(2L, result.get(6).get("netQty"));
        assertFalse(result.get(0).containsKey("channel"));
    }
}
