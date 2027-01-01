package org.dromara.fawrs.subscription;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class SubscriptionTermPolicyTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 31, 12, 0);

    @Test
    void extendsAnActivePeriodFromItsCurrentExpiry() {
        LocalDateTime current = LocalDateTime.of(2027, 1, 15, 0, 0);

        assertEquals(LocalDateTime.of(2027, 2, 15, 0, 0),
            SubscriptionTermPolicy.nextExpiry(current, NOW, 1));
    }

    @Test
    void startsAnExpiredPeriodFromTheRenewalTime() {
        LocalDateTime current = LocalDateTime.of(2026, 12, 1, 0, 0);

        assertEquals(NOW.plusMonths(12), SubscriptionTermPolicy.nextExpiry(current, NOW, 12));
    }

    @Test
    void startsAMissingPeriodFromTheRenewalTime() {
        assertEquals(NOW.plusMonths(1), SubscriptionTermPolicy.nextExpiry(null, NOW, 1));
    }

    @Test
    void allowsRenewalUntilTheLastInstantOfTheGracePeriod() {
        LocalDateTime expiry = LocalDateTime.of(2026, 12, 31, 0, 0);

        assertTrue(SubscriptionTermPolicy.inGrace(expiry, expiry.plusDays(7).minusNanos(1), 7));
        assertFalse(SubscriptionTermPolicy.inGrace(expiry, expiry.plusDays(7).plusNanos(1), 7));
        assertFalse(SubscriptionTermPolicy.inGrace(null, NOW, 7));
    }
}
