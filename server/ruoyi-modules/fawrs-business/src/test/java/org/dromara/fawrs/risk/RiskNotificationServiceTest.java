package org.dromara.fawrs.risk;

import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.service.MpSubscribeService;
import org.dromara.fawrs.notify.service.NotifyBotService;
import org.dromara.fawrs.notify.service.NotifyService;
import org.dromara.fawrs.notify.service.NotifyScenePolicyService;
import org.dromara.fawrs.notify.service.NotifySubscriptionService;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.qrcode.service.WeworkApiClient;
import org.dromara.fawrs.risk.domain.QrcodeRiskAlert;
import org.dromara.fawrs.risk.domain.QrcodeRiskConfig;
import org.dromara.fawrs.risk.domain.QrcodeRiskDelivery;
import org.dromara.fawrs.risk.domain.QrcodeRiskRecipient;
import org.dromara.fawrs.risk.mapper.QrcodeRiskAlertMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskDeliveryMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskRecipientMapper;
import org.dromara.fawrs.risk.service.RiskAlertService;
import org.dromara.fawrs.risk.service.RiskConfigService;
import org.dromara.fawrs.risk.service.RiskNotificationService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class RiskNotificationServiceTest {

    @Mock private QrcodeRiskAlertMapper alertMapper;
    @Mock private QrcodeRiskRecipientMapper recipientMapper;
    @Mock private QrcodeRiskDeliveryMapper deliveryMapper;
    @Mock private RiskConfigService configService;
    @Mock private RiskAlertService alertService;
    @Mock private NotifyService notifyService;
    @Mock private MpSubscribeService mpSubscribeService;
    @Mock private NotifyBotService botService;
    @Mock private WeworkApiClient weworkApiClient;
    @Mock private TenantWeworkConfigService weworkConfigService;
    @Mock private IntegrationProperties integrationProperties;
    @Mock private NotifySubscriptionService subscriptionService;
    @Mock private NotifyScenePolicyService policyService;
    @InjectMocks private RiskNotificationService notificationService;

    @Test
    void smsEscalationRespectsDisabledAndDueTime() {
        QrcodeRiskConfig config = QrcodeRiskConfig.defaults("100001");
        QrcodeRiskAlert alert = new QrcodeRiskAlert();
        alert.setActions("NOTIFY,FREEZE_STAFF_COMMISSION");
        alert.setFirstNotifyTime(LocalDateTime.of(2026, 12, 28, 10, 0));
        LocalDateTime now = LocalDateTime.of(2026, 12, 28, 10, 31);

        assertTrue(notificationService.escalationDue(config, alert, now));

        config.setSmsEscalationMinutes(0);
        assertFalse(notificationService.escalationDue(config, alert, now));

        config.setSmsEscalationMinutes(30);
        alert.setSmsEscalatedTime(now);
        assertFalse(notificationService.escalationDue(config, alert, now));

        alert.setSmsEscalatedTime(null);
        alert.setActions("FREEZE_STAFF_COMMISSION");
        assertFalse(notificationService.escalationDue(config, alert, now));
    }

    @Test
    void dispatchSkipsExternalNotificationWhenNotifyActionIsDisabled() {
        QrcodeRiskAlert alert = alert();
        alert.setActions("FREEZE_CODE_CLAIM");
        when(alertMapper.selectList(any())).thenReturn(List.of(alert));

        notificationService.dispatchPending();

        verify(recipientMapper, never()).selectList(any());
        verify(alertService, never()).issueLink(any(), anyString(), any());
        verify(deliveryMapper, never()).insert(any(QrcodeRiskDelivery.class));
    }

    @Test
    void dispatchOnlyUsesChannelsEnabledForEachRecipient() {
        QrcodeRiskAlert alert = alert();
        alert.setActions("NOTIFY");
        alert.setNotifyChannels("SMS");
        QrcodeRiskRecipient recipient = recipient();
        recipient.setChannels("WECOM");
        when(alertMapper.selectList(any())).thenReturn(List.of(alert));
        when(recipientMapper.selectList(any())).thenReturn(List.of(recipient));

        notificationService.dispatchPending();

        verify(alertService, never()).issueLink(any(), anyString(), any());
        verify(deliveryMapper, never()).insert(any(QrcodeRiskDelivery.class));
        verify(alertMapper).updateById(alert);
    }

    @Test
    void dispatchSkipsReceiversNotSubscribedToRiskAlerts() {
        QrcodeRiskAlert alert = alert();
        alert.setActions("NOTIFY");
        alert.setNotifyChannels("WECOM");
        QrcodeRiskRecipient recipient = recipient();
        recipient.setScenes("low_balance,arrears");
        when(alertMapper.selectList(any())).thenReturn(List.of(alert));
        when(recipientMapper.selectList(any())).thenReturn(List.of(recipient));

        notificationService.dispatchPending();

        verify(alertService, never()).issueLink(any(), anyString(), any());
        verify(deliveryMapper, never()).insert(any(QrcodeRiskDelivery.class));
    }

    @Test
    void wecomFailureIsRecordedWithoutThrowing() {
        QrcodeRiskAlert alert = alert();
        QrcodeRiskRecipient recipient = recipient();
        when(weworkConfigService.getByTenant("100001")).thenReturn(null);

        notificationService.deliver(alert, recipient, QrcodeRiskAlert.CHANNEL_WECOM,
            "https://example.test/handle/token", false, LocalDateTime.now());

        ArgumentCaptor<QrcodeRiskDelivery> captor = ArgumentCaptor.forClass(QrcodeRiskDelivery.class);
        verify(deliveryMapper).insert(captor.capture());
        assertEquals("1", captor.getValue().getStatus());
        assertEquals("WECOM", captor.getValue().getChannel());
    }

    @Test
    void smsSuccessUsesDirectNotifyAndMarksDeliverySuccess() {
        QrcodeRiskAlert alert = alert();
        QrcodeRiskRecipient recipient = recipient();
        NotifyLog log = new NotifyLog();
        log.setStatus(NotifyLog.STATUS_SUCCESS);
        when(notifyService.sendDirect(eq("100001"), eq("risk_alert"),
            eq(NotifyLog.CHANNEL_ALIYUN_SMS), eq("13800000000"), anyMap())).thenReturn(log);

        notificationService.deliver(alert, recipient, QrcodeRiskAlert.CHANNEL_SMS,
            "https://example.test/handle/token", true, LocalDateTime.now());

        ArgumentCaptor<QrcodeRiskDelivery> captor = ArgumentCaptor.forClass(QrcodeRiskDelivery.class);
        verify(deliveryMapper).insert(captor.capture());
        assertEquals("0", captor.getValue().getStatus());
        assertEquals("1", captor.getValue().getEscalation());
        verify(notifyService).sendDirect(eq("100001"), eq("risk_alert"),
            eq(NotifyLog.CHANNEL_ALIYUN_SMS), eq("13800000000"), anyMap());
    }

    @Test
    void mpSubscribeSuccessIsRecordedInRiskDelivery() {
        QrcodeRiskAlert alert = alert();
        QrcodeRiskRecipient recipient = recipient();
        recipient.setPrincipalType("SYS_USER");
        recipient.setPrincipalId(901L);
        when(mpSubscribeService.send(any(NotifyLog.class), anyMap())).thenAnswer(invocation -> {
            NotifyLog row = invocation.getArgument(0);
            row.setStatus(NotifyLog.STATUS_SUCCESS);
            return row;
        });

        notificationService.deliver(alert, recipient, QrcodeRiskAlert.CHANNEL_MP_SUBSCRIBE,
            "https://example.test/handle/token", false, LocalDateTime.now());

        ArgumentCaptor<QrcodeRiskDelivery> captor = ArgumentCaptor.forClass(QrcodeRiskDelivery.class);
        verify(deliveryMapper).insert(captor.capture());
        assertEquals("0", captor.getValue().getStatus());
        assertEquals("MP_SUBSCRIBE", captor.getValue().getChannel());
    }

    @Test
    void dispatchSendsRiskBotsWithoutPersonalRecipients() {
        QrcodeRiskAlert alert = alert();
        alert.setActions("NOTIFY");
        alert.setNotifyChannels("WECOM_BOT");
        when(alertMapper.selectList(any())).thenReturn(List.of(alert));
        when(recipientMapper.selectList(any())).thenReturn(List.of());
        when(policyService.filterChannels(eq("100001"), eq("risk_alert"), any()))
            .thenReturn(Set.of("WECOM_BOT"));
        when(botService.hasEnabledScene("100001", "risk_alert")).thenReturn(true);
        when(alertService.issueLink(eq(201L), eq("100001"), any())).thenReturn("raw-token");
        IntegrationProperties.Qrcode qrcode = org.mockito.Mockito.mock(IntegrationProperties.Qrcode.class);
        when(integrationProperties.getQrcode()).thenReturn(qrcode);
        when(qrcode.getClaimBaseUrl()).thenReturn("https://example.test/fawrs/qrcode/landing");

        notificationService.dispatchPending();

        verify(botService).sendScene(eq("100001"), eq("risk_alert"), eq("售后风险预警"),
            org.mockito.ArgumentMatchers.contains("raw-token"), anyString());
        verify(alertMapper).updateById(alert);
    }

    @Test
    void historicalNonTenantRecipientIsNeverDelivered() {
        QrcodeRiskAlert alert = alert();
        alert.setActions("NOTIFY");
        alert.setNotifyChannels("WECOM");
        QrcodeRiskRecipient recipient = recipient();
        recipient.setOwnerScope("STORE");
        recipient.setScenes("risk_alert");
        recipient.setChannels("WECOM");
        when(alertMapper.selectList(any())).thenReturn(List.of(alert));
        when(recipientMapper.selectList(any())).thenReturn(List.of(recipient));

        notificationService.dispatchPending();

        verify(subscriptionService, never()).enabledChannels(any(), anyString());
        verify(alertService, never()).issueLink(any(), anyString(), any());
        verify(deliveryMapper, never()).insert(any(QrcodeRiskDelivery.class));
    }

    @Test
    void policyRemovingSmsPreventsRiskLinkAndDelivery() {
        QrcodeRiskAlert alert = alert();
        alert.setActions("NOTIFY");
        alert.setNotifyChannels("SMS");
        QrcodeRiskRecipient recipient = recipient();
        when(alertMapper.selectList(any())).thenReturn(List.of(alert));
        when(recipientMapper.selectList(any())).thenReturn(List.of(recipient));
        when(subscriptionService.enabledChannels(301L, "risk_alert")).thenReturn(Set.of("SMS"));
        when(policyService.filterChannels(eq("100001"), eq("risk_alert"), any()))
            .thenReturn(Set.of());

        notificationService.dispatchPending();

        verify(alertService, never()).issueLink(any(), anyString(), any());
        verify(deliveryMapper, never()).insert(any(QrcodeRiskDelivery.class));
    }

    private QrcodeRiskAlert alert() {
        QrcodeRiskAlert alert = new QrcodeRiskAlert();
        alert.setId(201L);
        alert.setTenantId("100001");
        alert.setType(QrcodeRiskAlert.TYPE_CODE);
        alert.setTargetName("TRACE001");
        alert.setTriggerCount(2);
        return alert;
    }

    private QrcodeRiskRecipient recipient() {
        QrcodeRiskRecipient recipient = new QrcodeRiskRecipient();
        recipient.setId(301L);
        recipient.setTenantId("100001");
        recipient.setOwnerScope("TENANT");
        recipient.setName("负责人");
        recipient.setWecomUserid("zhangsan");
        recipient.setPhone("13800000000");
        recipient.setMpOpenid("openid");
        return recipient;
    }
}
