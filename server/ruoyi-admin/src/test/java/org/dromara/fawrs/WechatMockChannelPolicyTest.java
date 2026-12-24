package org.dromara.fawrs;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.integration.IntegrationCheckService;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.integration.mp.MockMpPlatformService;
import org.dromara.fawrs.integration.pay.MockPayService;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class WechatMockChannelPolicyTest {

    @Mock
    private IntegrationProperties properties;
    @Mock
    private TenantWeworkConfigService tenantWeworkConfigService;
    @InjectMocks
    private MockPayService payService;
    @InjectMocks
    private MockMpPlatformService mpService;
    @InjectMocks
    private IntegrationCheckService integrationCheckService;

    @Test
    void mockPayOrderIsRejectedWhenMockDisabled() {
        when(properties.isWechatMockAllowed()).thenReturn(false);
        ServiceException error = assertThrows(ServiceException.class, () -> payService.createRechargeOrder(
            "100001", "ORDER-1", new BigDecimal("0.01"), "测试", null));
        assertTrue(error.getMessage().contains("模拟微信支付已禁用"));
    }

    @Test
    void forgedMockPayNotifyIsRejectedWhenMockDisabled() {
        when(properties.isWechatMockAllowed()).thenReturn(false);
        ServiceException error = assertThrows(ServiceException.class,
            () -> payService.verifyNotify(Map.of(), "{\"outTradeNo\":\"ORDER-1\",\"tradeState\":\"SUCCESS\"}"));
        assertTrue(error.getMessage().contains("模拟微信支付回调已禁用"));
    }

    @Test
    void mockMpSendIsRejectedWhenMockDisabled() {
        when(properties.isWechatMockAllowed()).thenReturn(false);
        ServiceException error = assertThrows(ServiceException.class,
            () -> mpService.sendTemplateMessage("openid", "tpl", Map.of("content", "test")));
        assertTrue(error.getMessage().contains("模拟公众号消息已禁用"));
    }

    @Test
    void tenantWeworkCheckReportsDisabledMockInsteadOfFakeSuccess() {
        lenient().when(properties.isWechatMockAllowed()).thenReturn(false);
        when(tenantWeworkConfigService.getByTenant("100001")).thenReturn(null);

        Map<String, Object> result = integrationCheckService.checkTenantWework("100001");

        assertEquals("501", result.get("status"));
        assertTrue(String.valueOf(result.get("message")).contains("演示企微/红包通道已禁用"));
    }
}
