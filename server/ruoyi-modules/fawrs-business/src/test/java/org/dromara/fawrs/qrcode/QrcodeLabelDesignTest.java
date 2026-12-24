package org.dromara.fawrs.qrcode;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.qrcode.dto.QrcodeLabelDesign;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("dev")
class QrcodeLabelDesignTest {

    @Test
    void missingErrorCorrectionDefaultsToLegacyLevelL() {
        QrcodeLabelDesign design = QrcodeLabelDesign.parse(designJson(null), new BigDecimal("40"), new BigDecimal("30"));

        assertEquals("L", design.getElements().get(0).getErrorCorrectionLevel());
    }

    @Test
    void normalizesSupportedErrorCorrectionLevel() {
        QrcodeLabelDesign design = QrcodeLabelDesign.parse(designJson(" q "), new BigDecimal("40"), new BigDecimal("30"));

        assertEquals("Q", design.getElements().get(0).getErrorCorrectionLevel());
    }

    @Test
    void rejectsUnsupportedErrorCorrectionLevel() {
        assertThrows(ServiceException.class,
            () -> QrcodeLabelDesign.parse(designJson("X"), new BigDecimal("40"), new BigDecimal("30")));
    }

    private String designJson(String errorCorrectionLevel) {
        String levelProperty = errorCorrectionLevel == null
            ? "" : ",\"errorCorrectionLevel\":\"" + errorCorrectionLevel + "\"";
        return "{\"version\":1,\"elements\":["
            + "{\"id\":\"qr\",\"type\":\"qrcode\",\"x\":2,\"y\":2,\"w\":17,\"h\":17"
            + levelProperty + "}]}";
    }
}
