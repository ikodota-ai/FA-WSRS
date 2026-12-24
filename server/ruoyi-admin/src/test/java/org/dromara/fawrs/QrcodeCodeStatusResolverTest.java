package org.dromara.fawrs;

import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeDisplayStatus;
import org.dromara.fawrs.qrcode.service.QrcodeCodeStatusResolver;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class QrcodeCodeStatusResolverTest {

    private final QrcodeCodeStatusResolver resolver = new QrcodeCodeStatusResolver();

    @Test
    void resolvesReportClaimAndReturnStates() {
        QrcodeUniqueCode code = new QrcodeUniqueCode();
        code.setStatus(QrcodeUniqueCode.STATUS_UNREPORTED);
        assertEquals(QrcodeDisplayStatus.WAIT_REPORT, resolver.resolve(code, null).status());

        code.setReturnFlag("1");
        assertEquals(QrcodeDisplayStatus.RETURNED, resolver.resolve(code, null).status());

        code.setStatus(QrcodeUniqueCode.STATUS_REPORTED);
        code.setReturnFlag("0");
        QrcodeCodeStatusResolver.ClaimStatusView waitClaim = resolver.resolve(code, null);
        assertEquals(QrcodeDisplayStatus.WAIT_CLAIM, waitClaim.status());
        assertTrue(waitClaim.claimable());

        code.setClaimInflightNo("BILL001");
        assertFalse(resolver.resolve(code, null).claimable());
        assertEquals(QrcodeDisplayStatus.CLAIMING, resolver.resolve(code, null).status());

        code.setClaimInflightNo(null);
        QrcodePaymentOrder unknown = new QrcodePaymentOrder();
        unknown.setStatus(QrcodePaymentOrder.STATUS_UNKNOWN);
        assertEquals(QrcodeDisplayStatus.CLAIMING, resolver.resolve(code, unknown).status());

        code.setStatus(QrcodeUniqueCode.STATUS_CLAIMED);
        QrcodeCodeStatusResolver.ClaimStatusView claimed = resolver.resolve(code, null);
        assertEquals(QrcodeDisplayStatus.CLAIMED, claimed.status());
        assertTrue(claimed.ownerOnlyAmount());

        code.setReturnFlag("1");
        assertEquals(QrcodeDisplayStatus.CLAIMED_RETURNED, resolver.resolve(code, null).status());
    }
}
