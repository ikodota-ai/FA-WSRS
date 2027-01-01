package org.dromara.fawrs.subscription;

import java.time.LocalDateTime;

public final class SubscriptionTermPolicy {

    private SubscriptionTermPolicy() {
    }

    public static LocalDateTime nextExpiry(LocalDateTime current, LocalDateTime now, int months) {
        if (months <= 0) {
            throw new IllegalArgumentException("续费月数必须大于 0");
        }
        LocalDateTime base = current != null && current.isAfter(now) ? current : now;
        return base.plusMonths(months);
    }

    public static boolean inGrace(LocalDateTime expiry, LocalDateTime now, int graceDays) {
        return expiry != null && now.isAfter(expiry) && !now.isAfter(expiry.plusDays(graceDays));
    }
}
