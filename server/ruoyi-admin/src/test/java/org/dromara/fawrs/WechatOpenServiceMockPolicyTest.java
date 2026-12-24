package org.dromara.fawrs;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.wechatopen.service.WechatOpenApiClient;
import org.dromara.fawrs.wechatopen.service.WechatOpenCrypto;
import org.dromara.fawrs.wechatopen.mapper.WechatOpenAuthorizerMapper;
import org.dromara.fawrs.wechatopen.service.WechatOpenService;
import org.dromara.fawrs.wechatopen.controller.WechatOpenNotifyController;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

@Tag("dev")
class WechatOpenServiceMockPolicyTest {

    private IntegrationProperties properties;
    private WechatOpenService wechatOpenService;

    @BeforeEach
    void setUp() {
        properties = new IntegrationProperties();
        properties.getMp().setProvider("mock");
        properties.setWechatMockAllowed(false);
        wechatOpenService = new WechatOpenService(
            mock(WechatOpenAuthorizerMapper.class),
            mock(WechatOpenCrypto.class),
            properties,
            mock(WechatOpenApiClient.class));
    }

    @Test
    void preAuthRejectsMockWhenDisabled() {
        ServiceException error = assertThrows(ServiceException.class,
            () -> wechatOpenService.preAuthUrl("100001"));

        assertEquals(501, error.getCode());
        assertTrue(error.getMessage().contains("演示通道已禁用"));
    }

    @Test
    void plaintextMockNotifyIsRejectedWhenDisabled() {
        WechatOpenNotifyController controller = new WechatOpenNotifyController(
            wechatOpenService,
            mock(WechatOpenApiClient.class),
            mock(org.dromara.fawrs.wechatopen.service.ReleaseService.class),
            properties,
            new ObjectMapper());

        ServiceException error = assertThrows(ServiceException.class,
            () -> controller.notify("{}", null, null, null, null));

        assertEquals(501, error.getCode());
        assertTrue(error.getMessage().contains("模拟事件通道已禁用"));
    }
}
