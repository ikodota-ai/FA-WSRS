package org.dromara.fawrs;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.billing.controller.PayNotifyController;
import org.dromara.fawrs.billing.service.RechargeService;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.integration.pay.PayService;
import org.dromara.fawrs.notify.mapper.TenantNotifyMapper;
import org.dromara.fawrs.notify.service.MpOauthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class WechatMockEntryPointPolicyTest {

    @Mock
    private PayService payService;
    @Mock
    private RechargeService rechargeService;
    @Mock
    private TenantNotifyMapper tenantNotifyMapper;

    private IntegrationProperties properties;
    private PayNotifyController payController;
    private MpOauthService mpOauthService;

    @BeforeEach
    void setUp() {
        properties = new IntegrationProperties();
        properties.setWechatMockAllowed(false);
        properties.getPay().setProvider("mock");
        properties.getMp().setProvider("mock");
        payController = new PayNotifyController(payService, rechargeService, properties);
        mpOauthService = new MpOauthService(properties, tenantNotifyMapper);
    }

    @Test
    void forgedMockRechargeCannotCreditWhenMockDisabled() {
        ServiceException error = assertThrows(ServiceException.class,
            () -> payController.mockNotify(Map.of("orderNo", "ORDER-1")));

        assertTrue(error.getMessage().contains("模拟支付回调已禁用"), error.getMessage());
        verifyNoInteractions(rechargeService);
    }

    @Test
    void mockOauthBindUrlCannotCreateStateWhenMockDisabled() {
        ServiceException error = assertThrows(ServiceException.class,
            () -> mpOauthService.buildBindUrl("100001"));

        assertTrue(error.getMessage().contains("演示公众号 OAuth 已禁用"), error.getMessage());
        verifyNoInteractions(tenantNotifyMapper);
    }

    @Test
    void mockOauthCallbackCannotConsumeStateOrWriteOpenidWhenDisabled() {
        ServiceException error = assertThrows(ServiceException.class,
            () -> mpOauthService.mockCallback(null));

        assertTrue(error.getMessage().contains("演示公众号 OAuth 已禁用"), error.getMessage());
        verifyNoInteractions(tenantNotifyMapper);
    }
}
