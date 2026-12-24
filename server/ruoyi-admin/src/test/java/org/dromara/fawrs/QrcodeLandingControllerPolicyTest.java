package org.dromara.fawrs;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.qrcode.controller.QrcodeLandingController;
import org.dromara.fawrs.qrcode.service.QrcodeClaimTicketService;
import org.dromara.fawrs.qrcode.service.QrcodeCustomerPrizeService;
import org.dromara.fawrs.qrcode.service.QrcodeCustomerSessionService;
import org.dromara.fawrs.qrcode.service.QrcodeLandingService;
import org.dromara.fawrs.qrcode.service.QrcodePrizeListRenderer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import jakarta.servlet.http.HttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class QrcodeLandingControllerPolicyTest {

    @Mock
    private QrcodeLandingService landingService;
    @Mock
    private QrcodeCustomerSessionService customerSessionService;
    @Mock
    private QrcodeCustomerPrizeService customerPrizeService;
    @Mock
    private QrcodeClaimTicketService claimTicketService;
    @Mock
    private QrcodePrizeListRenderer prizeListRenderer;
    @Mock
    private HttpServletRequest request;
    @InjectMocks
    private QrcodeLandingController controller;

    @Test
    void explicitPayoutConfigErrorIsShownToCustomer() {
        when(landingService.doClaim("CODE", "SIGN", "wmock", null, "127.0.0.1", null))
            .thenThrow(new ServiceException("现金红包/转账演示通道已禁用，请配置真实企业微信或微信支付凭证", 501));
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");

        String html = controller.doClaim("CODE", "SIGN", "wmock", null, request);

        assertTrue(html.contains("暂时无法领取"), html);
        assertTrue(html.contains("现金红包/转账演示通道已禁用"), html);
    }
}
