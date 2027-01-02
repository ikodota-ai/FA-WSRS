package org.dromara.fawrs.notify;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.notify.domain.NotifyReceiver;
import org.dromara.fawrs.notify.mapper.NotifyLogMapper;
import org.dromara.fawrs.notify.mapper.NotifyReceiverMapper;
import org.dromara.fawrs.notify.service.NotifyDeliveryService;
import org.dromara.fawrs.notify.service.NotifyPersonalService;
import org.dromara.fawrs.notify.service.NotifyScenePolicyService;
import org.dromara.fawrs.notify.service.NotifySubscriptionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class NotifyPersonalServiceTest {

    @Mock private NotifyReceiverMapper receiverMapper;
    @Mock private NotifySubscriptionService subscriptionService;
    @Mock private NotifyScenePolicyService policyService;
    @Mock private NotifyDeliveryService deliveryService;
    @Mock private NotifyLogMapper logMapper;

    private NotifyPersonalService service;
    private AutoCloseable tenantHelper;

    @BeforeEach
    void setUp() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, NotifyReceiver.class);
        TableInfoHelper.initTableInfo(assistant, NotifyLog.class);
        var mocked = mockStatic(TenantHelper.class);
        mocked.when(() -> TenantHelper.ignore(any(Supplier.class)))
            .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(0)).get());
        tenantHelper = mocked;
        service = new NotifyPersonalService(receiverMapper, subscriptionService,
            policyService, deliveryService, logMapper);
    }

    @AfterEach
    void tearDown() throws Exception {
        tenantHelper.close();
    }

    @Test
    void missingReceiverIsCreatedForSalespersonAndDeliversPreferredChannels() {
        when(receiverMapper.selectOne(any())).thenReturn(null);
        when(receiverMapper.insert(any(NotifyReceiver.class))).thenAnswer(invocation -> {
            invocation.<NotifyReceiver>getArgument(0).setId(70L);
            return 1;
        });
        when(subscriptionService.enabledChannels(70L, "sale_reported")).thenReturn(Set.of("IN_APP"));
        when(policyService.filterChannels("100001", "sale_reported", Set.of("IN_APP")))
            .thenReturn(Set.of("IN_APP"));
        when(logMapper.selectList(any())).thenReturn(List.of());

        service.notifySalesperson("100001", 55L, "店员甲", "sale_reported",
            "销售上报成功", "本单2件", "77", "/pages/sale/detail?id=77");

        ArgumentCaptor<NotifyReceiver> receiverCaptor = ArgumentCaptor.forClass(NotifyReceiver.class);
        verify(receiverMapper).insert(receiverCaptor.capture());
        NotifyReceiver receiver = receiverCaptor.getValue();
        assertEquals("SELF", receiver.getOwnerScope());
        assertEquals(55L, receiver.getOwnerId());
        assertEquals(NotifyPrincipal.SALESPERSON, receiver.getPrincipalType());
        assertEquals(55L, receiver.getPrincipalId());
        verify(deliveryService).deliverChannels(eq("100001"), eq(receiver), anyString(),
            eq("销售上报成功"), eq("本单2件"), eq("sale_reported"), eq("77"),
            eq("/pages/sale/detail?id=77"), eq(Set.of("IN_APP")));
    }

    @Test
    void disabledPreferenceSkipsDelivery() {
        NotifyReceiver receiver = receiver();
        when(receiverMapper.selectOne(any())).thenReturn(receiver);
        when(subscriptionService.enabledChannels(70L, "sale_reported")).thenReturn(Set.of());

        service.notifySalesperson("100001", 55L, "店员甲", "sale_reported",
            "销售上报成功", "本单2件", "77", "/pages/sale/detail?id=77");

        verify(deliveryService, never()).deliverChannels(anyString(), any(), anyString(),
            anyString(), anyString(), anyString(), anyString(), anyString(), anyCollection());
    }

    @Test
    void alreadyAttemptedChannelIsNotSentAgainForSameOrder() {
        NotifyReceiver receiver = receiver();
        NotifyLog existing = new NotifyLog();
        existing.setChannel("IN_APP");
        when(receiverMapper.selectOne(any())).thenReturn(receiver);
        when(subscriptionService.enabledChannels(70L, "sale_reported"))
            .thenReturn(Set.of("IN_APP", "MP_SUBSCRIBE"));
        when(policyService.filterChannels(eq("100001"), eq("sale_reported"), anySet()))
            .thenReturn(Set.of("IN_APP", "MP_SUBSCRIBE"));
        when(logMapper.selectList(any())).thenReturn(List.of(existing));

        service.notifySalesperson("100001", 55L, "店员甲", "sale_reported",
            "销售上报成功", "本单2件", "77", "/pages/sale/detail?id=77");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<String>> channels = ArgumentCaptor.forClass(Collection.class);
        verify(deliveryService).deliverChannels(eq("100001"), eq(receiver), anyString(),
            anyString(), anyString(), anyString(), eq("77"), anyString(), channels.capture());
        assertEquals(List.of("MP_SUBSCRIBE"), List.copyOf(channels.getValue()));
    }

    @Test
    void employeeUsesSysUserPrincipalInsteadOfSalesperson() {
        when(receiverMapper.selectOne(any())).thenReturn(null);
        when(receiverMapper.insert(any(NotifyReceiver.class))).thenAnswer(invocation -> {
            invocation.<NotifyReceiver>getArgument(0).setId(71L);
            return 1;
        });
        when(subscriptionService.enabledChannels(71L, "warehouse_exception")).thenReturn(Set.of("IN_APP"));
        when(policyService.filterChannels("100001", "warehouse_exception", Set.of("IN_APP")))
            .thenReturn(Set.of("IN_APP"));
        when(logMapper.selectList(any())).thenReturn(List.of());

        service.notifyEmployee("100001", 901L, "仓管甲", "warehouse_exception",
            "发货异常待处理", "异常2件", "12", "/pages/warehouse/mall-orders");

        ArgumentCaptor<NotifyReceiver> captor = ArgumentCaptor.forClass(NotifyReceiver.class);
        verify(receiverMapper).insert(captor.capture());
        assertEquals(NotifyPrincipal.SYS_USER, captor.getValue().getPrincipalType());
        assertEquals(901L, captor.getValue().getOwnerId());
    }

    private NotifyReceiver receiver() {
        NotifyReceiver receiver = new NotifyReceiver();
        receiver.setId(70L);
        receiver.setTenantId("100001");
        receiver.setOwnerScope("SELF");
        receiver.setOwnerId(55L);
        receiver.setPrincipalType(NotifyPrincipal.SALESPERSON);
        receiver.setPrincipalId(55L);
        receiver.setName("店员甲");
        receiver.setStatus("0");
        return receiver;
    }
}
