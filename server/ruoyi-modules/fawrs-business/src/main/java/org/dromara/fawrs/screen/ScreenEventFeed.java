package org.dromara.fawrs.screen;

import java.util.Comparator;
import java.util.List;

final class ScreenEventFeed {

    private ScreenEventFeed() {
    }

    static List<ScreenEventView> merge(int limit, List<List<ScreenEventView>> groups) {
        return groups.stream()
            .flatMap(List::stream)
            .sorted(Comparator
                .comparing(ScreenEventView::createTime,
                    Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(ScreenEventView::eventKey))
            .limit(limit)
            .toList();
    }
}
