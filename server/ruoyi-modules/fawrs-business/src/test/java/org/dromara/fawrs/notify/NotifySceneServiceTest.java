package org.dromara.fawrs.notify;

import org.dromara.fawrs.notify.catalog.NotifyOwnerScope;
import org.dromara.fawrs.notify.domain.NotifyReceiver;
import org.dromara.fawrs.notify.mapper.NotifyReceiverMapper;
import org.dromara.fawrs.notify.service.NotifyBotService;
import org.dromara.fawrs.notify.service.NotifyDeliveryService;
import org.dromara.fawrs.notify.service.NotifyScenePolicyService;
import org.dromara.fawrs.notify.service.NotifyScenePolicyService.EffectivePolicy;
import org.dromara.fawrs.notify.service.NotifySceneService;
import org.dromara.fawrs.notify.service.NotifyService;
import org.dromara.fawrs.notify.service.NotifySubscriptionService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class NotifySceneServiceTest {

    @Mock private NotifyReceiverMapper receiverMapper;
    @Mock private NotifyDeliveryService deliveryService;
    @Mock private NotifyService notifyService;
    @Mock private NotifyBotService botService;
    @Mock private NotifySubscriptionService subscriptionService;
    @Mock private NotifyScenePolicyService policyService;
    @InjectMocks private NotifySceneService sceneService;

    @Test
    void configuredSceneUsesOnlySubscriptionChannelsAndPolicySwitch() {
        NotifyReceiver receiver = tenantReceiver(7L);
        when(receiverMapper.selectList(any())).thenReturn(List.of(receiver));
        when(policyService.effective("100001", "low_balance")).thenReturn(
            new EffectivePolicy(true, Set.of("IN_APP", "SMS"), null, null, false));
        when(notifyService.renderScene("low_balance", Map.of("balance", "1"))).thenReturn("内容");
        when(subscriptionService.enabledChannels(7L, "low_balance"))
            .thenReturn(Set.of("IN_APP", "SMS"));
        when(policyService.filterChannels(eq("100001"), eq("low_balance"), any()))
            .thenReturn(Set.of("IN_APP"));

        sceneService.sendConfigured("100001", "low_balance", Map.of("balance", "1"));

        verify(deliveryService).deliverChannels(eq("100001"), eq(receiver), anyString(),
            anyString(), anyString(), eq("low_balance"), isNull(), isNull(), anyCollection());
    }

    @Test
    void disabledPolicyDoesNotFallBackToLegacyGlobalSender() {
        when(policyService.effective("100001", "low_balance"))
            .thenReturn(new EffectivePolicy(false, Set.of(), null, null, true));

        assertTrue(sceneService.sendConfigured("100001", "low_balance", Map.of()));

        verifyNoInteractions(deliveryService);
        verify(notifyService, never()).send(anyString(), anyString(), anyMap());
    }

    private NotifyReceiver tenantReceiver(Long id) {
        NotifyReceiver receiver = new NotifyReceiver();
        receiver.setId(id);
        receiver.setTenantId("100001");
        receiver.setOwnerScope(NotifyOwnerScope.TENANT);
        receiver.setStatus("0");
        receiver.setScenes("low_balance");
        receiver.setChannels("IN_APP,SMS");
        return receiver;
    }
}
