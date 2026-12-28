package org.dromara.fawrs.qrcode;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("dev")
class QrcodeLocationPolicyTest {

    @Test
    void blankPolicyDefaultsToBestEffort() {
        assertEquals(QrcodeActivity.LOCATION_BEST_EFFORT,
            QrcodeActivity.normalizeLocationPolicy(null));
        assertEquals(QrcodeActivity.LOCATION_BEST_EFFORT,
            QrcodeActivity.normalizeLocationPolicy("  "));
        QrcodeActivity activity = new QrcodeActivity();
        assertEquals(QrcodeActivity.LOCATION_BEST_EFFORT, activity.locationPolicyOrDefault());
    }

    @Test
    void acceptsThreeSupportedPolicies() {
        assertEquals(QrcodeActivity.LOCATION_DISABLED,
            QrcodeActivity.normalizeLocationPolicy("DISABLED"));
        assertEquals(QrcodeActivity.LOCATION_BEST_EFFORT,
            QrcodeActivity.normalizeLocationPolicy("BEST_EFFORT"));
        assertEquals(QrcodeActivity.LOCATION_REQUIRED,
            QrcodeActivity.normalizeLocationPolicy("REQUIRED"));
    }

    @Test
    void rejectsUnknownPolicy() {
        assertThrows(ServiceException.class,
            () -> QrcodeActivity.normalizeLocationPolicy("ALWAYS"));
    }
}
