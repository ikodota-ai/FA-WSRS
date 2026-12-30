package org.dromara.fawrs.notify;

import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.domain.NotifyReceiver;
import org.dromara.fawrs.notify.mapper.NotifyLogMapper;
import org.dromara.fawrs.notify.mapper.NotifyReceiverMapper;
import org.dromara.fawrs.notify.service.NotifyDeliveryService;
import org.dromara.fawrs.notify.service.NotifyDirectoryService;
import org.dromara.fawrs.notify.service.NotifyInboxService;
import org.dromara.fawrs.notify.service.MpSubscribeService;
import org.dromara.fawrs.notify.service.NotifyService;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.qrcode.service.WeworkApiClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class NotifyDeliveryServiceTest {

    @Mock private NotifyReceiverMapper receiverMapper;
    @Mock private NotifyDirectoryService directoryService;
    @Mock private NotifyInboxService inboxService;
    @Mock private NotifyService notifyService;
    @Mock private NotifyLogMapper logMapper;
    @Mock private TenantWeworkConfigService weworkConfigService;
    @Mock private WeworkApiClient weworkApiClient;
    @Mock private MpSubscribeService mpSubscribeService;

    private MockedStatic<TenantHelper> tenantHelper;
    private NotifyDeliveryService deliveryService;

    @BeforeEach
    void setUp() {
        tenantHelper = mockStatic(TenantHelper.class);
        tenantHelper.when(() -> TenantHelper.ignore(any(Supplier.class)))
            .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(0)).get());
        deliveryService = new NotifyDeliveryService(receiverMapper, directoryService, inboxService,
            notifyService, logMapper, weworkConfigService, weworkApiClient, mpSubscribeService);
    }

    @AfterEach
    void tearDown() {
        tenantHelper.close();
    }

    @Test
    void emptyReceiversStillCreatesBatchForBotOnlySend() {
        Map<String, Object> result = deliveryService.sendManual("100001", List.of(),
            "标题", "正文", "/fawrs/notify");

        assertNotNull(result.get("batchNo"));
        assertEquals(0, result.get("success"));
        assertEquals(0, result.get("failed"));
    }

    @Test
    void wecomFailureDoesNotBlockOfficialAccountChannel() {
        NotifyReceiver receiver = new NotifyReceiver();
        receiver.setId(7L);
        receiver.setTenantId("100001");
        receiver.setName("负责人");
        receiver.setWecomUserid("zhangsan");
        receiver.setMpOpenid("openid-1");
        receiver.setChannels("WECOM,WECHAT_MP");
        when(weworkConfigService.getByTenant("100001")).thenReturn(null);
        when(notifyService.sendDirect(any(NotifyLog.class), anyMap()))
            .thenAnswer(invocation -> invocation.getArgument(0));

        deliveryService.deliver("100001", receiver, "BATCH-1", "标题", "正文",
            "manual", "1", "/fawrs/notify");

        verify(weworkApiClient, org.mockito.Mockito.never())
            .sendApplicationText(any(), anyString(), anyString());
        verify(notifyService).sendDirect(any(NotifyLog.class), anyMap());
        verify(logMapper).insert(any(NotifyLog.class));
    }
}
