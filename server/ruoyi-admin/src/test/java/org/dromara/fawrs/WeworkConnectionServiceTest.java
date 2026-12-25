package org.dromara.fawrs;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.qrcode.service.WeworkApiClient;
import org.dromara.fawrs.qrcode.service.WeworkConnectionService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class WeworkConnectionServiceTest {

    @Mock
    private TenantWeworkConfigService configService;
    @Mock
    private WeworkApiClient apiClient;
    @InjectMocks
    private WeworkConnectionService connectionService;

    @Test
    void missingRealConfigFailsBeforeCallingWechat() {
        when(configService.getByTenant("100001")).thenReturn(null);

        ServiceException error = assertThrows(ServiceException.class,
            () -> connectionService.testConnection("100001"));

        assertTrue(error.getMessage().contains("请先在“企业微信基础应用”中保存"));
        verify(apiClient, never()).accessToken(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void successfulTokenCheckDoesNotReturnAccessToken() {
        TenantWeworkConfig config = new TenantWeworkConfig();
        config.setTenantId("100001");
        config.setProvider(TenantWeworkConfig.PROVIDER_WEWORK);
        config.setCorpId("ww-test");
        config.setCorpSecretEnc("encrypted-secret");
        when(configService.getByTenant("100001")).thenReturn(config);
        when(configService.supportsWeworkIdentity(config)).thenReturn(true);
        when(apiClient.accessToken(config, true)).thenReturn("must-not-leak");

        Map<String, Object> result = connectionService.testConnection("100001");

        assertEquals(true, result.get("connected"));
        assertFalse(result.containsKey("accessToken"));
        assertTrue(String.valueOf(result.get("message")).contains("不代表客户联系"));
        verify(apiClient).accessToken(config, true);
    }
}
