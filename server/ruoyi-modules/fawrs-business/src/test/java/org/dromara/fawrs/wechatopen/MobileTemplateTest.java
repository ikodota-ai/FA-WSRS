package org.dromara.fawrs.wechatopen;

import org.dromara.fawrs.wechatopen.service.MobileTemplate;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class MobileTemplateTest {

    @Test
    void missingOrUnknownTemplateFallsBackToWorkshop() {
        assertEquals(MobileTemplate.TAG_WORKSHOP.value(), MobileTemplate.normalize(null));
        assertEquals(MobileTemplate.TAG_WORKSHOP.value(), MobileTemplate.normalize(" "));
        assertEquals(MobileTemplate.TAG_WORKSHOP.value(), MobileTemplate.normalize("CUSTOM_CSS"));
    }

    @Test
    void supportsAllBuiltInTemplates() {
        assertEquals(MobileTemplate.NIGHT_FULFILLMENT.value(), MobileTemplate.normalize("night_fulfillment"));
        assertEquals(MobileTemplate.SOFT_RETAIL.value(), MobileTemplate.normalize("SOFT_RETAIL"));
        assertTrue(MobileTemplate.options().size() >= 3);
    }
}
