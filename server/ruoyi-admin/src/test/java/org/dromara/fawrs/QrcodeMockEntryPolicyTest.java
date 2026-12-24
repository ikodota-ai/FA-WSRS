package org.dromara.fawrs;

import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.service.QrcodeLandingService;
import org.dromara.fawrs.qrcode.service.LandingModel;
import org.dromara.fawrs.qrcode.service.QrcodeSignService;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class QrcodeMockEntryPolicyTest {

    @Mock
    private QrcodeUniqueCodeMapper uniqueCodeMapper;
    @Mock
    private QrcodeActivityMapper activityMapper;
    @Mock
    private QrcodeSignService signService;
    @Mock
    private TenantWeworkConfigService weworkConfigService;
    @Mock
    private IntegrationProperties integrationProperties;
    @Mock
    private org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper weworkBindMapper;
    @InjectMocks
    private QrcodeLandingService landingService;

    @Test
    void mockAddContactIsRejectedBeforeCreatingBindWhenMockDisabled() {
        QrcodeUniqueCode code = new QrcodeUniqueCode();
        code.setId(1L);
        code.setTenantId("100001");
        code.setActivityId(900001L);
        when(uniqueCodeMapper.selectOne(any())).thenReturn(code);
        when(signService.verify(anyString(), anyString(), anyLong(), anyString())).thenReturn(true);
        QrcodeActivity activity = new QrcodeActivity();
        activity.setClaimEnabled("1");
        when(activityMapper.selectById(900001L)).thenReturn(activity);
        when(weworkConfigService.supportsWeworkIdentity(any())).thenReturn(false);
        when(integrationProperties.isWechatMockAllowed()).thenReturn(false);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
            () -> landingService.mockBind("CODE", "SIGN"));

        assertTrue(error.getMessage().contains("演示加微已禁用"));
        verify(weworkBindMapper, never()).insert(any(
            org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind.class));
    }

    @Test
    void landingDoesNotShowDemoAddContactButtonWhenMockDisabled() {
        QrcodeUniqueCode code = new QrcodeUniqueCode();
        code.setTenantId("100001");
        when(weworkConfigService.getByTenant("100001")).thenReturn(null);
        when(weworkConfigService.supportsWeworkIdentity(null)).thenReturn(false);
        when(integrationProperties.isWechatMockAllowed()).thenReturn(false);

        LandingModel model = org.springframework.test.util.ReflectionTestUtils.invokeMethod(
            landingService, "weworkEntry", code, new QrcodeActivity(), java.util.List.of(),
            LandingModel.Brand.fallback(), "CODE", "SIGN", "title", "detail");

        org.junit.jupiter.api.Assertions.assertEquals("warn", model.theme());
        assertNull(model.actionUrl(), "不得展示演示加微入口");
        assertTrue(model.detail().contains("企业微信与红包配置"));
    }
}
