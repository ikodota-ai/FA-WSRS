package org.dromara.fawrs.qrcode;

import org.dromara.fawrs.qrcode.service.LandingModel;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class LandingModelLocationTest {

    @Test
    void locationStateSurvivesActionAndTraceTransforms() {
        LandingModel model = LandingModel.of("ok", "可领取", null, List.of(), LandingModel.Brand.fallback())
            .withAction("/fawrs/qrcode/claim/do", "立即领取", true,
                List.of(new String[]{"c", "TRACE-1"}, new String[]{"s", "SIGN"}))
            .withLocation("REQUIRED", false)
            .withTrace(List.of("品牌：测试"));

        assertEquals("REQUIRED", model.locationPolicy());
        assertFalse(model.locationAuthorized());
        assertEquals("/fawrs/qrcode/claim/do", model.actionUrl());
        assertEquals(2, model.actionHidden().size());

        LandingModel authorized = model.withLocation("REQUIRED", true);
        assertTrue(authorized.locationAuthorized());
        assertEquals("REQUIRED", authorized.locationPolicy());
    }
}
