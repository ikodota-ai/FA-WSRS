package org.dromara.fawrs;

import cn.hutool.crypto.digest.DigestUtil;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkCustomer;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkCustomerMapper;
import org.dromara.fawrs.qrcode.service.QrcodeCustomerService;
import org.dromara.fawrs.qrcode.service.QrcodeCustomerSessionService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
@Tag("dev")
class QrcodeCustomerSessionIntegrationTest {

    private static final String TENANT_A = "100001";
    private static final String UID = "wm-session-test-01";

    @Autowired
    private QrcodeCustomerSessionService sessionService;
    @Autowired
    private QrcodeCustomerService customerService;
    @Autowired
    private QrcodeWeworkCustomerMapper customerMapper;

    @Test
    void oauthStateIsOneTimeAndSessionResolvesStableCustomer() {
        QrcodeUniqueCode code = new QrcodeUniqueCode();
        code.setId(990001L);
        code.setTenantId(TENANT_A);

        String state = sessionService.createOAuthState(code);
        QrcodeCustomerSessionService.OAuthState parsed = sessionService.consumeOAuthState(state);
        assertEquals(code.getId(), parsed.codeId());
        assertEquals(TENANT_A, parsed.tenantId());
        assertThrows(ServiceException.class, () -> sessionService.consumeOAuthState(state));

        QrcodeWeworkCustomer customer = customerService.ensureCustomer(
            TENANT_A, UID, "staff-session", "OAUTH_EXISTING");
        try {
            String hash = DigestUtil.sha256Hex(UID);
            String sessionId = sessionService.createSession(customer.getId(), TENANT_A, hash);
            QrcodeWeworkCustomer current = sessionService.currentCustomer(sessionId).orElseThrow();
            assertEquals(customer.getId(), current.getId());
            assertTrue(sessionService.currentCustomer("forged-session").isEmpty());
        } finally {
            TenantHelper.dynamic(TENANT_A, () -> customerMapper.deleteById(customer.getId()));
        }
    }
}
