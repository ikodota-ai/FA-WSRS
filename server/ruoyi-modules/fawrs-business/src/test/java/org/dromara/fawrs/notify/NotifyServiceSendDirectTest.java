package org.dromara.fawrs.notify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.billing.mapper.FawrsPlatformConfigMapper;
import org.dromara.fawrs.billing.mapper.TenantContactMapper;
import org.dromara.fawrs.integration.mp.MpPlatformService;
import org.dromara.fawrs.integration.sms.SmsService;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.domain.TenantNotify;
import org.dromara.fawrs.notify.mapper.NotifyLogMapper;
import org.dromara.fawrs.notify.mapper.TenantNotifyMapper;
import org.dromara.fawrs.notify.service.MpSubscribeService;
import org.dromara.fawrs.notify.service.NotifyBotService;
import org.dromara.fawrs.notify.service.NotifyService;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.qrcode.service.WeworkApiClient;
import org.dromara.fawrs.scope.PlatformScopeService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Map;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doAnswer;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class NotifyServiceSendDirectTest {

    @Mock private NotifyLogMapper logMapper;
    @Mock private TenantNotifyMapper tenantNotifyMapper;
    @Mock private FawrsPlatformConfigMapper configMapper;
    @Mock private TenantContactMapper contactMapper;
    @Mock private ObjectProvider<SmsService> smsProvider;
    @Mock private ObjectProvider<MpPlatformService> mpProvider;
    @Mock private MpPlatformService mpPlatformService;
    @Mock private PlatformScopeService platformScopeService;
    @Mock private SmsService smsService;
    @Mock private MpSubscribeService mpSubscribeService;
    @Mock private NotifyBotService botService;
    @Mock private TenantWeworkConfigService weworkConfigService;
    @Mock private WeworkApiClient weworkApiClient;

    private MockedStatic<TenantHelper> tenantHelper;
    private NotifyService notifyService;

    @BeforeEach
    void setUp() {
        tenantHelper = mockStatic(TenantHelper.class);
        tenantHelper.when(() -> TenantHelper.ignore(any(Supplier.class)))
            .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(0)).get());
        tenantHelper.when(() -> TenantHelper.ignore(any(Runnable.class)))
            .thenAnswer(invocation -> {
                ((Runnable) invocation.getArgument(0)).run();
                return null;
            });
        notifyService = new NotifyService(logMapper, tenantNotifyMapper, configMapper, contactMapper,
            smsProvider, mpProvider, new ObjectMapper(), platformScopeService,
            mpSubscribeService, botService, weworkConfigService, weworkApiClient);
    }

    @AfterEach
    void tearDown() {
        tenantHelper.close();
    }

    @Test
    void directSendInsertsANewDeliveryLog() {
        when(smsProvider.getIfAvailable()).thenReturn(smsService);

        NotifyLog row = notifyService.sendDirect("100001", NotifyLog.SCENE_ARREARS,
            NotifyLog.CHANNEL_ALIYUN_SMS, "13800000000", Map.of("content", "测试"));

        verify(logMapper).insert(row);
        verify(logMapper, never()).updateById(any(NotifyLog.class));
    }

    @Test
    void directSendRecognizesUppercaseWechatMpChannel() {
        when(mpProvider.getIfAvailable()).thenReturn(mpPlatformService);

        NotifyLog row = notifyService.sendDirect("100001", NotifyLog.SCENE_ARREARS,
            "WECHAT_MP", "openid-1", Map.of("content", "测试"));

        assertEquals(NotifyLog.STATUS_SUCCESS, row.getStatus());
        verify(mpPlatformService).sendTemplateMessage(eq("openid-1"), eq(""), anyMap());
        verify(smsProvider, never()).getIfAvailable();
    }

    @Test
    void receiverMasksLegacyMpOpenid() {
        String openid = "oABCDEFG12345678";
        TenantNotify row = new TenantNotify();
        row.setTenantId("100001");
        row.setNotifyOpenid(openid);
        when(tenantNotifyMapper.selectOne(any())).thenReturn(row);

        TenantNotify result = notifyService.receiver("100001");

        assertNotEquals(openid, result.getNotifyOpenid());
        assertTrue(result.getNotifyOpenid().contains("*"));
    }

    @Test
    void saveReceiverKeepsOriginalOpenidWhenMaskIsSubmitted() {
        String openid = "oABCDEFG12345678";
        TenantNotify row = new TenantNotify();
        row.setTenantId("100001");
        row.setNotifyOpenid(openid);
        when(tenantNotifyMapper.selectOne(any())).thenReturn(row);

        notifyService.saveReceiver("100001", "oABC****5678", "13800000000");

        assertEquals(openid, row.getNotifyOpenid());
        assertEquals("13800000000", row.getNotifyPhone());
        verify(tenantNotifyMapper).updateById(row);
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageMasksOpenidForBothMpChannelNames() {
        NotifyLog oldChannel = new NotifyLog();
        oldChannel.setChannel(NotifyLog.CHANNEL_WECHAT_MP);
        oldChannel.setTarget("oABCDEFG12345678");
        NotifyLog newChannel = new NotifyLog();
        newChannel.setChannel("WECHAT_MP");
        newChannel.setTarget("oABCDEFG87654321");
        Page<NotifyLog> resultPage = new Page<>();
        resultPage.setRecords(List.of(oldChannel, newChannel));
        PageQuery pageQuery = org.mockito.Mockito.mock(PageQuery.class);
        doReturn(resultPage).when(pageQuery).build();
        doReturn(resultPage).when(logMapper).selectPage(any(Page.class), any());

        notifyService.page("100001", null, null, null, pageQuery, null);

        assertTrue(oldChannel.getTarget().contains("*"));
        assertTrue(newChannel.getTarget().contains("*"));
    }

    @Test
    void resendWeworkKeepsUseridAndNeverFallsBackToSms() {
        NotifyLog row = failedRow(NotifyLog.CHANNEL_WECOM, "zhangsan");
        when(logMapper.selectById(1L)).thenReturn(row);
        TenantWeworkConfig config = new TenantWeworkConfig();
        config.setCorpId("corp");
        config.setCorpSecretEnc("secret");
        config.setAgentId("100001");
        when(weworkConfigService.getByTenant("100001")).thenReturn(config);

        notifyService.resend(1L, null);

        assertEquals("zhangsan", row.getTarget());
        assertEquals(NotifyLog.STATUS_SUCCESS, row.getStatus());
        verify(weworkApiClient).sendApplicationText(config, "zhangsan", "正文");
        verify(tenantNotifyMapper, never()).selectOne(any());
        verify(smsProvider, never()).getIfAvailable();
        verify(logMapper).updateById(row);
    }

    @Test
    void resendMpSubscribeUsesSubscriptionService() {
        NotifyLog row = failedRow(NotifyLog.CHANNEL_MP_SUBSCRIBE, "SYS_USER:9");
        when(logMapper.selectById(1L)).thenReturn(row);
        doAnswer(invocation -> {
            NotifyLog current = invocation.getArgument(0);
            current.setStatus(NotifyLog.STATUS_SUCCESS);
            return current;
        }).when(mpSubscribeService).send(any(NotifyLog.class), any());

        notifyService.resend(1L, null);

        verify(mpSubscribeService).send(row, Map.of());
        verify(smsProvider, never()).getIfAvailable();
    }

    @Test
    void resendBotDelegatesToBotService() {
        NotifyLog row = failedRow(NotifyLog.CHANNEL_WECOM_BOT, "bot:7");
        when(logMapper.selectById(1L)).thenReturn(row);

        notifyService.resend(1L, null);

        verify(botService).resend(row);
        verify(smsProvider, never()).getIfAvailable();
    }

    @Test
    void resendInAppMakesTheExistingMessageVisibleAgain() {
        NotifyLog row = failedRow(NotifyLog.CHANNEL_IN_APP, "SYS_USER:9");
        row.setPrincipalType("SYS_USER");
        row.setPrincipalId(9L);
        when(logMapper.selectById(1L)).thenReturn(row);

        notifyService.resend(1L, null);

        assertEquals(NotifyLog.STATUS_SUCCESS, row.getStatus());
        assertEquals(null, row.getError());
        verify(logMapper).updateById(row);
        verify(smsProvider, never()).getIfAvailable();
    }

    private NotifyLog failedRow(String channel, String target) {
        NotifyLog row = new NotifyLog();
        row.setId(1L);
        row.setTenantId("100001");
        row.setScene("risk_alert");
        row.setChannel(channel);
        row.setTarget(target);
        row.setTitle("标题");
        row.setContent("正文");
        row.setStatus(NotifyLog.STATUS_FAIL);
        row.setError("old error");
        row.setRetryCount(0);
        row.setParams("{}");
        return row;
    }
}
