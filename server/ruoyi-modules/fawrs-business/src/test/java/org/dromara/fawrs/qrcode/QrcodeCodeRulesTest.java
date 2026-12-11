package org.dromara.fawrs.qrcode;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.qrcode.service.QrcodeCodeRules;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("dev")
class QrcodeCodeRulesTest {

    @Test
    void normalizesTracePrefix() {
        assertEquals("SY-", QrcodeCodeRules.normalizeTracePrefix(null));
        assertEquals("SY-", QrcodeCodeRules.normalizeTracePrefix(" sy- "));
        assertEquals("BX2026-", QrcodeCodeRules.normalizeTracePrefix("BX2026"));
        assertEquals("A_B-", QrcodeCodeRules.normalizeTracePrefix("a_b---"));
    }

    @Test
    void rejectsInvalidTracePrefix() {
        assertThrows(ServiceException.class, () -> QrcodeCodeRules.normalizeTracePrefix("BAD/前缀"));
        assertThrows(ServiceException.class, () -> QrcodeCodeRules.normalizeTracePrefix("X".repeat(33)));
    }

    @Test
    void sequenceExpandsBeyondRequestedWidth() {
        assertEquals("0001", QrcodeCodeRules.formatSequence(1, 4));
        assertEquals("10000", QrcodeCodeRules.formatSequence(10000, 4));
        assertThrows(ServiceException.class, () -> QrcodeCodeRules.formatSequence(0, 4));
        assertThrows(ServiceException.class, () -> QrcodeCodeRules.formatSequence(1, 21));
    }

    @Test
    void formatsItemCodeWithEnterpriseBarcodeAndSequence() {
        assertEquals("690000000001-00000001",
            QrcodeCodeRules.formatItemCode(" 690000000001 ", 1, 8));
    }

    @Test
    void rejectsItemCodeLongerThan96Characters() {
        assertThrows(ServiceException.class,
            () -> QrcodeCodeRules.validateItemCodeLength("X".repeat(97)));
    }
}
