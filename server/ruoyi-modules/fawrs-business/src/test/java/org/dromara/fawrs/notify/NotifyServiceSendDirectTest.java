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
import org.dromara.fawrs.notify.service.NotifyService;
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
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doReturn;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class NotifyServiceSendDirectTest {

    @Mock private NotifyLogMapper logMapper;
    @Mock private TenantNotifyMapper tenantNotifyMapper;
    @Mock private FawrsPlatformConfigMapper configMapper;
    @Mock private TenantContactMapper contactMapper;
    @Mock private ObjectProvider<SmsService> smsProvider;
    @Mock private ObjectProvider<MpPlatformService> mpProvider;
    @Mock private PlatformScopeService platformScopeService;
    @Mock private SmsService smsService;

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
            smsProvider, mpProvider, new ObjectMapper(), platformScopeService);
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
}
