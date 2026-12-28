package org.dromara.fawrs.qrcode.service;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class QrcodeContactWayReadinessTest {

    @Mock
    private TenantWeworkConfigService configService;

    @Test
    void boundOwnerDoesNotRequireGlobalContactUserids() {
        TenantWeworkConfig config = new TenantWeworkConfig();
        config.setContactUserids(null);
        when(configService.msgReady(config)).thenReturn(true);
        Salesperson owner = new Salesperson();
        owner.setWecomUserid("zhangsan");

        assertDoesNotThrow(() -> QrcodeContactWayService
            .ensureContactChannelReady(configService, config, owner));
    }

    @Test
    void noOwnerRequiresGlobalContactUserids() {
        TenantWeworkConfig config = new TenantWeworkConfig();
        config.setContactUserids(" ");
        when(configService.msgReady(config)).thenReturn(true);

        ServiceException error = assertThrows(ServiceException.class, () ->
            QrcodeContactWayService.ensureContactChannelReady(configService, config, null));
        assertTrue(error.getMessage().contains("接待成员"));
    }

    @Test
    void missingBaseMessagingConfigStillBlocksBothModes() {
        TenantWeworkConfig config = new TenantWeworkConfig();
        when(configService.msgReady(config)).thenReturn(false);

        ServiceException error = assertThrows(ServiceException.class, () ->
            QrcodeContactWayService.ensureContactChannelReady(configService, config, null));
        assertTrue(error.getMessage().contains("基础应用"));
    }
}
