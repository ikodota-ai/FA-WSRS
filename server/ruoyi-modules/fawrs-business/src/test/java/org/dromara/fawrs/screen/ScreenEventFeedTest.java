package org.dromara.fawrs.screen;

import org.dromara.common.core.exception.ServiceException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("dev")
class ScreenEventFeedTest {

    private ScreenEventView event(String key, LocalDateTime time) {
        return new ScreenEventView(key, "STORE_REPORT", "STORE", "SALE",
            "XS" + key, null, null, 1L, "门店", null, null, "张三",
            "鞋垫 均色/26 ×1", 1, null, time);
    }

    @Test
    void mergesGroupsByTimeAndAppliesGlobalLimit() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 30, 20, 0);
        List<ScreenEventView> first = List.of(
            event("A", now.minusMinutes(1)), event("C", now.minusMinutes(3)));
        List<ScreenEventView> second = List.of(
            event("B", now.minusMinutes(2)), event("D", now.minusMinutes(4)));

        List<ScreenEventView> result = ScreenEventFeed.merge(3, List.of(first, second));

        assertEquals(List.of("A", "B", "C"),
            result.stream().map(ScreenEventView::eventKey).toList());
    }

    @Test
    void nullTimesComeLastAndEqualTimesUseEventKey() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 30, 20, 0);

        List<ScreenEventView> result = ScreenEventFeed.merge(10, List.of(List.of(
            event("B", now), event("A", now), event("C", null))));

        assertEquals(List.of("A", "B", "C"),
            result.stream().map(ScreenEventView::eventKey).toList());
    }

    @Test
    void normalizesDirectionAndAcceptsLimitBoundaries() {
        assertEquals(ScreenDirection.ALL, ScreenDirection.normalize(null));
        assertEquals(ScreenDirection.ALL, ScreenDirection.normalize("  "));
        assertEquals(ScreenDirection.RETURN, ScreenDirection.normalize(" return "));
        assertEquals(1, ScreenEventService.validateLimit(1));
        assertEquals(100, ScreenEventService.validateLimit(100));
    }

    @Test
    void rejectsInvalidDirectionAndLimit() {
        assertThrows(ServiceException.class, () -> ScreenDirection.normalize("REFUND"));
        assertThrows(ServiceException.class,
            () -> ScreenEventService.validateLimit(0));
        assertThrows(ServiceException.class,
            () -> ScreenEventService.validateLimit(101));
    }
}
