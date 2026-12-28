package org.dromara.fawrs.qrcode;

import jakarta.servlet.http.HttpServletRequest;
import org.dromara.fawrs.qrcode.controller.QrcodeLandingController;
import org.dromara.fawrs.qrcode.service.LandingModel;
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

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class QrcodeLandingLocationPageTest {

    @Mock private QrcodeLandingService landingService;
    @Mock private QrcodeCustomerSessionService customerSessionService;
    @Mock private QrcodeCustomerPrizeService customerPrizeService;
    @Mock private QrcodeClaimTicketService claimTicketService;
    @Mock private QrcodePrizeListRenderer prizeListRenderer;
    @Mock private HttpServletRequest request;
    @InjectMocks private QrcodeLandingController controller;

    @Test
    void requiredLocationDisablesClaimUntilAuthorizedAndPostsSignedContext() {
        LandingModel model = claimModel().withLocation("REQUIRED", false);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(landingService.claimPage("TRACE-1", "SIGN-1", "uid-1", null, "127.0.0.1", null))
            .thenReturn(model);

        String html = controller.claim("TRACE-1", "SIGN-1", "uid-1", null, request);

        assertTrue(html.contains("id=\"location-panel\""), html);
        assertTrue(html.contains("id=\"claim-submit\" disabled=\"disabled\""), html);
        assertTrue(html.contains("/fawrs/qrcode/location/report"), html);
        assertTrue(html.contains("enableHighAccuracy:false"), html);
        assertTrue(html.contains("timeout:5000"), html);
        assertTrue(html.contains("maximumAge:300000"), html);
        assertTrue(html.contains("不持续追踪轨迹"), html);
    }

    @Test
    void recentAuthorizationLeavesClaimEnabled() {
        LandingModel model = claimModel().withLocation("REQUIRED", true);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(landingService.claimPage("TRACE-1", "SIGN-1", "uid-1", null, "127.0.0.1", null))
            .thenReturn(model);

        String html = controller.claim("TRACE-1", "SIGN-1", "uid-1", null, request);

        assertFalse(html.contains("disabled=\"disabled\""), html);
        assertTrue(html.contains("近期已完成定位验证"), html);
    }

    private LandingModel claimModel() {
        return LandingModel.of("ok", "可领取", null, List.of(), LandingModel.Brand.fallback())
            .withAction("/fawrs/qrcode/claim/do", "立即领取", true,
                List.of(new String[]{"c", "TRACE-1"}, new String[]{"s", "SIGN-1"},
                    new String[]{"uid", "uid-1"}));
    }
}
