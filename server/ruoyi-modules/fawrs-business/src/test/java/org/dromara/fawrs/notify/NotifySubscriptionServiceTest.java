package org.dromara.fawrs.notify;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.notify.catalog.NotifyOwnerScope;
import org.dromara.fawrs.notify.catalog.NotifySceneCatalog;
import org.dromara.fawrs.notify.domain.NotifyReceiver;
import org.dromara.fawrs.notify.domain.NotifySubscription;
import org.dromara.fawrs.notify.mapper.NotifyReceiverMapper;
import org.dromara.fawrs.notify.mapper.NotifySubscriptionMapper;
import org.dromara.fawrs.notify.service.NotifySubscriptionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class NotifySubscriptionServiceTest {

    @Mock private NotifySubscriptionMapper subscriptionMapper;
    @Mock private NotifyReceiverMapper receiverMapper;
    private NotifySubscriptionService service;

    @BeforeEach
    void setUp() {
        service = new NotifySubscriptionService(subscriptionMapper, receiverMapper, new NotifySceneCatalog());
    }

    @Test
    void tenantReceiverCannotSavePersonalScene() {
        NotifyReceiver receiver = receiver(7L, NotifyOwnerScope.TENANT);
        NotifySubscriptionService.SceneSelection selection =
            new NotifySubscriptionService.SceneSelection("sale_reported", true, List.of("IN_APP"));

        assertThrows(ServiceException.class, () -> service.saveScene(receiver, selection));
    }

    @Test
    void savingSceneSynchronizesLegacyColumnsForRollback() {
        NotifyReceiver receiver = receiver(7L, NotifyOwnerScope.TENANT);
        AtomicReference<NotifySubscription> inserted = new AtomicReference<>();
        when(subscriptionMapper.selectOne(any())).thenReturn(null);
        when(subscriptionMapper.insert(any(NotifySubscription.class))).thenAnswer(invocation -> {
            NotifySubscription row = invocation.getArgument(0);
            row.setId(91L);
            inserted.set(row);
            return 1;
        });
        when(subscriptionMapper.selectList(any())).thenAnswer(invocation -> List.of(inserted.get()));

        service.saveScene(receiver, new NotifySubscriptionService.SceneSelection(
            "risk_alert", true, List.of("IN_APP", "WECOM")));

        ArgumentCaptor<NotifyReceiver> captor = ArgumentCaptor.forClass(NotifyReceiver.class);
        verify(receiverMapper).updateById(captor.capture());
        assertEquals("risk_alert", captor.getValue().getScenes());
        assertEquals("IN_APP,WECOM", captor.getValue().getChannels());
    }

    @Test
    void missingSubscriptionMeansNoAutomaticChannelEvenIfLegacyColumnsArePopulated() {
        when(subscriptionMapper.selectOne(any())).thenReturn(null);

        assertTrue(service.enabledChannels(7L, "risk_alert").isEmpty());
    }

    @Test
    void missingPersonalSubscriptionUsesDefaultInAppOnly() {
        when(subscriptionMapper.selectOne(any())).thenReturn(null);

        assertEquals(List.of("IN_APP"), List.copyOf(service.enabledChannels(7L, "sale_reported")));
        assertEquals(List.of("IN_APP"), List.copyOf(service.enabledChannels(7L, "sale_returned")));
    }

    @Test
    void explicitlyDisabledPersonalSubscriptionStaysOff() {
        NotifySubscription row = new NotifySubscription();
        row.setEnabled(false);
        row.setChannels("IN_APP");
        when(subscriptionMapper.selectOne(any())).thenReturn(row);

        assertTrue(service.enabledChannels(7L, "sale_reported").isEmpty());
    }

    private NotifyReceiver receiver(Long id, String ownerScope) {
        NotifyReceiver receiver = new NotifyReceiver();
        receiver.setId(id);
        receiver.setTenantId("100001");
        receiver.setOwnerScope(ownerScope);
        receiver.setScenes("risk_alert");
        receiver.setChannels("IN_APP,SMS");
        receiver.setStatus("0");
        return receiver;
    }
}
