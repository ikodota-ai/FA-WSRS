package org.dromara.fawrs;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.billing.service.BillingParamService;
import org.dromara.fawrs.qrcode.service.QrcodeClaimConfigService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("dev")
class QrcodeClaimConfigServiceTest {

    @Test
    void environmentMinimumHasPriorityOverPlatformValue() {
        MockEnvironment environment = new MockEnvironment()
            .withProperty("FAWRS_INTEGRATION_QRCODE_MIN_REDPACK_FEN", "150");
        BillingParamService billingParamService = mock(BillingParamService.class);
        QrcodeClaimConfigService service = new QrcodeClaimConfigService(environment, billingParamService);

        assertEquals(150, service.minimumAmountFen());
        verifyNoInteractions(billingParamService);
    }

    @Test
    void invalidPlatformValuesFallBackToDefaults() {
        MockEnvironment environment = new MockEnvironment();
        BillingParamService billingParamService = mock(BillingParamService.class);
        when(billingParamService.platformValue(QrcodeClaimConfigService.KEY_MIN_AMOUNT, null))
            .thenReturn("not-a-number");
        when(billingParamService.platformValue(QrcodeClaimConfigService.KEY_TICKET_HOURS, null))
            .thenReturn("999");
        QrcodeClaimConfigService service = new QrcodeClaimConfigService(environment, billingParamService);

        assertEquals(100, service.minimumAmountFen());
        assertEquals(24, service.claimTicketHours());
    }

    @Test
    void saveValidationRejectsOutOfRangeIntegers() {
        QrcodeClaimConfigService service = new QrcodeClaimConfigService(
            new MockEnvironment(), mock(BillingParamService.class));

        assertDoesNotThrow(() -> service.validatePlatformValue(
            QrcodeClaimConfigService.KEY_MIN_AMOUNT, "100"));
        assertDoesNotThrow(() -> service.validatePlatformValue(
            QrcodeClaimConfigService.KEY_MIN_AMOUNT, "199999"));
        assertThrows(ServiceException.class, () -> service.validatePlatformValue(
            QrcodeClaimConfigService.KEY_MIN_AMOUNT, "99"));
        assertThrows(ServiceException.class, () -> service.validatePlatformValue(
            QrcodeClaimConfigService.KEY_MIN_AMOUNT, "200000"));
        assertThrows(ServiceException.class, () -> service.validatePlatformValue(
            QrcodeClaimConfigService.KEY_TICKET_HOURS, "0"));
        assertThrows(ServiceException.class, () -> service.validatePlatformValue(
            QrcodeClaimConfigService.KEY_TICKET_HOURS, "169"));
    }
}
