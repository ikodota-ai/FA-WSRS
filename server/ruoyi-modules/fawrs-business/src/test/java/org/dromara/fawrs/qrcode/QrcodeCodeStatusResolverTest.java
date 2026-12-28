package org.dromara.fawrs.qrcode;

import org.dromara.fawrs.qrcode.domain.QrcodeDisplayStatus;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.service.QrcodeCodeStatusResolver;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Tag("dev")
class QrcodeCodeStatusResolverTest {

    private final QrcodeCodeStatusResolver resolver = new QrcodeCodeStatusResolver();

    @Test
    void successFromPreviousCycleDoesNotClaimReturnedCode() {
        QrcodeUniqueCode code = new QrcodeUniqueCode();
        code.setId(88L);
        code.setCurrentCycleId(2002L);
        code.setStatus(QrcodeUniqueCode.STATUS_UNREPORTED);
        code.setReturnFlag("1");

        QrcodePaymentOrder oldOrder = new QrcodePaymentOrder();
        oldOrder.setCycleId(2001L);
        oldOrder.setStatus(QrcodePaymentOrder.STATUS_SUCCESS);

        QrcodeCodeStatusResolver.ClaimStatusView view = resolver.resolve(code, oldOrder);

        assertEquals(QrcodeDisplayStatus.RETURNED, view.status());
    }

    @Test
    void successFromCurrentCycleClaimsCode() {
        QrcodeUniqueCode code = new QrcodeUniqueCode();
        code.setId(88L);
        code.setCurrentCycleId(2002L);
        code.setStatus(QrcodeUniqueCode.STATUS_UNREPORTED);

        QrcodePaymentOrder currentOrder = new QrcodePaymentOrder();
        currentOrder.setCycleId(2002L);
        currentOrder.setStatus(QrcodePaymentOrder.STATUS_SUCCESS);

        QrcodeCodeStatusResolver.ClaimStatusView view = resolver.resolve(code, currentOrder);

        assertEquals(QrcodeDisplayStatus.CLAIMED, view.status());
    }
}
