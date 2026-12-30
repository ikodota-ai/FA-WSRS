package org.dromara.fawrs.notify;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.notify.service.NotifyLinkPolicy;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("dev")
class NotifyPrincipalTest {

    @Test
    void acceptsSupportedPrincipal() {
        NotifyPrincipal principal = new NotifyPrincipal("000001", NotifyPrincipal.SYS_USER, 12L, "管理员");

        assertEquals("000001", principal.tenantId());
        assertEquals("SYS_USER", principal.type());
        assertEquals(12L, principal.id());
    }

    @Test
    void rejectsUnknownPrincipalTypeAndMissingId() {
        assertThrows(ServiceException.class,
            () -> new NotifyPrincipal("000001", "CUSTOMER", 12L, "顾客"));
        assertThrows(ServiceException.class,
            () -> new NotifyPrincipal("000001", NotifyPrincipal.SALESPERSON, null, "店员"));
    }

    @Test
    void allowsOnlyRelativeApplicationLinks() {
        assertEquals("/fawrs/risk/index?id=8", NotifyLinkPolicy.sanitize("/fawrs/risk/index?id=8"));
        assertEquals("/pages/notify/index", NotifyLinkPolicy.sanitize("pages/notify/index"));
        assertNull(NotifyLinkPolicy.sanitize("https://evil.example/phish"));
        assertNull(NotifyLinkPolicy.sanitize("//evil.example/phish"));
        assertNull(NotifyLinkPolicy.sanitize("javascript:alert(1)"));
    }
}
