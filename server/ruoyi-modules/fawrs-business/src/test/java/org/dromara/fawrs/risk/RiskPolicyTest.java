package org.dromara.fawrs.risk;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.risk.domain.QrcodeRiskAlert;
import org.dromara.fawrs.risk.domain.QrcodeRiskConfig;
import org.dromara.fawrs.risk.service.RiskPolicy;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class RiskPolicyTest {

    @Test
    void defaultsAreValidAndMatchConfirmedThresholds() {
        QrcodeRiskConfig config = QrcodeRiskConfig.defaults("100001");

        RiskPolicy.validate(config);

        assertEquals(2, config.getCodeThreshold());
        assertEquals(2, config.getStaffThreshold());
        assertEquals(30, config.getStaffWindowDays());
        assertEquals("0", config.getStoreEnabled());
        assertEquals(5, config.getStoreThreshold());
        assertEquals(30, config.getSmsEscalationMinutes());
    }

    @Test
    void parsesDistinctActionsAndIgnoresBlankValues() {
        Set<String> actions = RiskPolicy.actions(
            " NOTIFY, FREEZE_CODE_CLAIM,,FREEZE_CODE_CLAIM ");

        assertEquals(Set.of(QrcodeRiskAlert.ACTION_NOTIFY,
            QrcodeRiskAlert.ACTION_FREEZE_CODE_CLAIM), actions);
    }

    @Test
    void rejectsActionThatDoesNotBelongToDimension() {
        QrcodeRiskConfig config = QrcodeRiskConfig.defaults("100001");
        config.setCodeActions("NOTIFY,BLOCK_NEW_CLAIMS");

        ServiceException error = assertThrows(ServiceException.class,
            () -> RiskPolicy.validate(config));

        assertTrue(error.getMessage().contains("码风险动作"));
    }

    @Test
    void rejectsInvalidThresholdAndNotificationChannel() {
        QrcodeRiskConfig badThreshold = QrcodeRiskConfig.defaults("100001");
        badThreshold.setStaffThreshold(0);
        assertThrows(ServiceException.class, () -> RiskPolicy.validate(badThreshold));

        QrcodeRiskConfig badChannel = QrcodeRiskConfig.defaults("100001");
        badChannel.setNotifyChannels("IN_APP,UNKNOWN");
        assertThrows(ServiceException.class, () -> RiskPolicy.validate(badChannel));
    }

    @Test
    void windowUsesLaterOfReleaseAndConfiguredDays() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 28, 12, 0);
        LocalDateTime released = now.minusDays(5);

        assertEquals(released, RiskPolicy.windowStart(now, 30, released));
        assertEquals(now.minusDays(30), RiskPolicy.windowStart(now, 30, null));
        assertEquals(released, RiskPolicy.windowStart(now, 0, released));
        assertEquals(LocalDateTime.of(2020, 1, 1, 0, 0),
            RiskPolicy.windowStart(now, 0, null, LocalDateTime.of(2020, 1, 1, 0, 0)));
    }
}
