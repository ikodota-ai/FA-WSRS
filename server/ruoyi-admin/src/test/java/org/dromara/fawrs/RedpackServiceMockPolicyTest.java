package org.dromara.fawrs;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.qrcode.gateway.RedpackGateway;
import org.dromara.fawrs.qrcode.gateway.RedpackService;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class RedpackServiceMockPolicyTest {

    @Mock
    private TenantWeworkConfigService configService;
    @Mock
    private RedpackGateway redpackGateway;
    @Mock
    private IntegrationProperties properties;
    @InjectMocks
    private RedpackService redpackService;

    @Test
    void unconfiguredTenantCannotSilentlyUseMockPayoutWhenMockDisabled() {
        when(configService.getByTenant("100001")).thenReturn(null);
        when(properties.isWechatMockAllowed()).thenReturn(false);

        ServiceException error = assertThrows(ServiceException.class,
            () -> redpackService.assertReady("100001"));

        assertEquals(501, error.getCode());
        assertTrue(error.getMessage().contains("演示通道已禁用"));
    }
}
