package org.dromara.fawrs.risk.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.notify.catalog.NotifyOwnerScope;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.notify.service.NotifyInboxService;
import org.dromara.fawrs.notify.service.NotifyLinkPolicy;
import org.dromara.fawrs.notify.service.MpSubscribeService;
import org.dromara.fawrs.notify.service.NotifyBotService;
import org.dromara.fawrs.notify.service.NotifyService;
import org.dromara.fawrs.notify.service.NotifyScenePolicyService;
import org.dromara.fawrs.notify.service.NotifySubscriptionService;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.qrcode.service.WeworkApiClient;
import org.dromara.fawrs.risk.domain.QrcodeRiskAlert;
import org.dromara.fawrs.risk.domain.QrcodeRiskDelivery;
import org.dromara.fawrs.risk.domain.QrcodeRiskRecipient;
import org.dromara.fawrs.risk.mapper.QrcodeRiskAlertMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskDeliveryMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskRecipientMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class RiskNotificationService {

    public static final String SCENE_RISK_ALERT = "risk_alert";

    private final QrcodeRiskAlertMapper alertMapper;
    private final QrcodeRiskRecipientMapper recipientMapper;
    private final QrcodeRiskDeliveryMapper deliveryMapper;
    private final RiskConfigService configService;
    private final RiskAlertService alertService;
    private final NotifyService notifyService;
    private final NotifyInboxService inboxService;
    private final MpSubscribeService mpSubscribeService;
    private final NotifyBotService botService;
    private final WeworkApiClient weworkApiClient;
    private final TenantWeworkConfigService weworkConfigService;
    private final IntegrationProperties integrationProperties;
    private final NotifySubscriptionService subscriptionService;
    private final NotifyScenePolicyService policyService;

    public void dispatchPending() {
        LocalDateTime now = LocalDateTime.now();
        List<QrcodeRiskAlert> pending = TenantHelper.ignore(() -> alertMapper.selectList(
            new LambdaQueryWrapper<QrcodeRiskAlert>()
                .eq(QrcodeRiskAlert::getStatus, QrcodeRiskAlert.STATUS_OPEN)
                .isNull(QrcodeRiskAlert::getFirstNotifyTime)
                .apply("find_in_set('NOTIFY', actions)")
                .orderByAsc(QrcodeRiskAlert::getId)
                .last("limit 100")));
        for (QrcodeRiskAlert alert : pending) {
            try {
                TenantHelper.ignore(() -> dispatch(alert, false, now));
            } catch (Exception e) {
                log.warn("[风险通知] 首次通知处理失败 alertId={} : {}", alert.getId(), e.getMessage());
            }
        }
    }

    public void escalateSms() {
        LocalDateTime now = LocalDateTime.now();
        List<QrcodeRiskAlert> candidates = TenantHelper.ignore(() -> alertMapper.selectList(
            new LambdaQueryWrapper<QrcodeRiskAlert>()
                .eq(QrcodeRiskAlert::getStatus, QrcodeRiskAlert.STATUS_OPEN)
                .isNotNull(QrcodeRiskAlert::getFirstNotifyTime)
                .isNull(QrcodeRiskAlert::getSmsEscalatedTime)
                .apply("find_in_set('NOTIFY', actions)")
                .orderByAsc(QrcodeRiskAlert::getFirstNotifyTime)
                .last("limit 100")));
        for (QrcodeRiskAlert alert : candidates) {
            try {
                var config = configService.get(alert.getTenantId());
                if (!escalationDue(config, alert, now)) {
                    continue;
                }
                TenantHelper.ignore(() -> dispatch(alert, true, now));
                alert.setSmsEscalatedTime(now);
                alert.setUpdateTime(now);
                TenantHelper.ignore(() -> alertMapper.updateById(alert));
            } catch (Exception e) {
                log.warn("[风险通知] 短信升级失败 alertId={} : {}", alert.getId(), e.getMessage());
            }
        }
    }

    public boolean escalationDue(org.dromara.fawrs.risk.domain.QrcodeRiskConfig config,
                                  QrcodeRiskAlert alert, LocalDateTime now) {
        if (!RiskPolicy.actions(alert.getActions()).contains(QrcodeRiskAlert.ACTION_NOTIFY)) {
            return false;
        }
        if (config.getSmsEscalationMinutes() == null || config.getSmsEscalationMinutes() <= 0) {
            return false;
        }
        if (alert.getFirstNotifyTime() == null || alert.getSmsEscalatedTime() != null) {
            return false;
        }
        return !alert.getFirstNotifyTime().plusMinutes(config.getSmsEscalationMinutes()).isAfter(now);
    }

    private void dispatch(QrcodeRiskAlert alert, boolean escalation, LocalDateTime now) {
        if (!RiskPolicy.actions(alert.getActions()).contains(QrcodeRiskAlert.ACTION_NOTIFY)) {
            return;
        }
        var config = configService.get(alert.getTenantId());
        List<QrcodeRiskRecipient> configuredRecipients = recipientMapper.selectList(
            new LambdaQueryWrapper<QrcodeRiskRecipient>()
                .eq(QrcodeRiskRecipient::getTenantId, alert.getTenantId())
                .eq(QrcodeRiskRecipient::getOwnerScope, NotifyOwnerScope.TENANT)
                .eq(QrcodeRiskRecipient::getStatus, "0")
                .orderByAsc(QrcodeRiskRecipient::getId));
        Set<String> channels = escalation ? Set.of(QrcodeRiskAlert.CHANNEL_SMS)
            : RiskPolicy.actions(alert.getNotifyChannels());
        Map<Long, Set<String>> allowedByRecipient = new LinkedHashMap<>();
        List<QrcodeRiskRecipient> recipients = new ArrayList<>();
        for (QrcodeRiskRecipient recipient : configuredRecipients) {
            if (!NotifyOwnerScope.TENANT.equals(recipient.getOwnerScope())) {
                continue;
            }
            Set<String> subscribed = subscriptionService.enabledChannels(
                recipient.getId(), SCENE_RISK_ALERT);
            Set<String> requested = channels.stream()
                .filter(subscribed::contains)
                .collect(java.util.stream.Collectors.toSet());
            Set<String> allowed = policyService.filterChannels(
                alert.getTenantId(), SCENE_RISK_ALERT, requested);
            allowedByRecipient.put(recipient.getId(), allowed);
            recipients.add(recipient);
        }
        boolean botAllowed = channels.contains(QrcodeRiskAlert.CHANNEL_WECOM_BOT)
            && policyService.filterChannels(alert.getTenantId(), SCENE_RISK_ALERT,
                Set.of(QrcodeRiskAlert.CHANNEL_WECOM_BOT))
                .contains(QrcodeRiskAlert.CHANNEL_WECOM_BOT);
        boolean botEnabled = botAllowed
            && botService.hasEnabledScene(alert.getTenantId(), SCENE_RISK_ALERT);
        boolean hasDeliverableTarget = botEnabled || recipients.stream().anyMatch(recipient ->
            allowedByRecipient.getOrDefault(recipient.getId(), Set.of()).stream()
            .anyMatch(channel -> StringUtils.isNotBlank(target(recipient, channel))));
        String url = null;
        if (hasDeliverableTarget) {
            String rawToken = alertService.issueLink(alert.getId(), alert.getTenantId(), now);
            url = handleUrl(rawToken);
        }
        if (url != null) {
            for (QrcodeRiskRecipient recipient : recipients) {
                for (String channel : allowedByRecipient.getOrDefault(recipient.getId(), Set.of())) {
                    if (StringUtils.isBlank(target(recipient, channel))) {
                        continue;
                    }
                    deliver(alert, recipient, channel, url, escalation, now);
                }
            }
            if (channels.contains(QrcodeRiskAlert.CHANNEL_WECOM_BOT)) {
                botService.sendScene(alert.getTenantId(), SCENE_RISK_ALERT, "售后风险预警",
                    content(alert, url), "risk-" + alert.getId() + "-" + System.currentTimeMillis());
            }
        }
        if (!escalation) {
            if (alert.getFirstNotifyTime() == null) {
                alert.setFirstNotifyTime(now);
            }
            alert.setLastNotifyTime(now);
            alert.setUpdateTime(now);
            alertMapper.updateById(alert);
        }
    }

    public void deliver(QrcodeRiskAlert alert, QrcodeRiskRecipient recipient, String channel,
                        String url, boolean escalation, LocalDateTime now) {
        QrcodeRiskDelivery delivery = new QrcodeRiskDelivery();
        delivery.setTenantId(alert.getTenantId());
        delivery.setAlertId(alert.getId());
        delivery.setRecipientId(recipient.getId());
        delivery.setChannel(channel);
        delivery.setTarget(target(recipient, channel));
        delivery.setEscalation(escalation ? "1" : "0");
        delivery.setCreateTime(now);
        try {
            if (QrcodeRiskAlert.CHANNEL_IN_APP.equals(channel)) {
                if (recipient.getPrincipalId() == null || StringUtils.isBlank(recipient.getPrincipalType())) {
                    throw new ServiceException("站内通知未绑定系统主体");
                }
                NotifyPrincipal principal = new NotifyPrincipal(alert.getTenantId(),
                    recipient.getPrincipalType(), recipient.getPrincipalId(), recipient.getName());
                inboxService.createInApp(principal, new NotifyInboxService.InAppMessage(
                    "risk-" + alert.getId() + "-" + System.currentTimeMillis(),
                    "售后风险预警", content(alert, url), SCENE_RISK_ALERT,
                    String.valueOf(alert.getId()), relativeLink(url)));
            } else if (QrcodeRiskAlert.CHANNEL_WECOM.equals(channel)) {
                TenantWeworkConfig config = weworkConfigService.getByTenant(alert.getTenantId());
                if (config == null || StringUtils.isAnyBlank(config.getCorpId(),
                    configServiceCorpSecret(config), config.getAgentId())) {
                    throw new ServiceException("企微基础应用凭证未配置完整");
                }
                weworkApiClient.sendApplicationText(config, recipient.getWecomUserid(),
                    content(alert, url));
            } else if (QrcodeRiskAlert.CHANNEL_MP_SUBSCRIBE.equals(channel)) {
                NotifyLog row = new NotifyLog();
                row.setTenantId(alert.getTenantId());
                row.setScene(SCENE_RISK_ALERT);
                row.setChannel(NotifyLog.CHANNEL_MP_SUBSCRIBE);
                row.setTarget(delivery.getTarget());
                row.setPrincipalType(recipient.getPrincipalType());
                row.setPrincipalId(recipient.getPrincipalId());
                row.setRecipientName(recipient.getName());
                row.setTitle("售后风险预警");
                row.setContent(content(alert, url));
                row.setBizType(SCENE_RISK_ALERT);
                row.setBizId(String.valueOf(alert.getId()));
                row.setLink(relativeLink(url));
                NotifyLog result = mpSubscribeService.send(row, params(alert, url));
                if (result == null || !NotifyLog.STATUS_SUCCESS.equals(result.getStatus())) {
                    throw new ServiceException(result == null ? "订阅消息未返回结果" : result.getError());
                }
            } else {
                String notifyChannel = QrcodeRiskAlert.CHANNEL_WECHAT_MP.equals(channel)
                    ? NotifyLog.CHANNEL_WECHAT_MP : NotifyLog.CHANNEL_ALIYUN_SMS;
                NotifyLog result = notifyService.sendDirect(alert.getTenantId(), SCENE_RISK_ALERT,
                    notifyChannel, delivery.getTarget(), params(alert, url));
                if (result == null || !NotifyLog.STATUS_SUCCESS.equals(result.getStatus())) {
                    throw new ServiceException(result == null ? "通知通道未返回结果" : result.getError());
                }
            }
            delivery.setStatus("0");
        } catch (Exception e) {
            delivery.setStatus("1");
            delivery.setError(truncate(e.getMessage(), 500));
            log.warn("[风险通知] 投递失败 alertId={} recipientId={} channel={} : {}",
                alert.getId(), recipient.getId(), channel, e.getMessage());
        }
        deliveryMapper.insert(delivery);
    }

    private String configServiceCorpSecret(TenantWeworkConfig config) {
        return config.getCorpSecretEnc();
    }

    private String content(QrcodeRiskAlert alert, String url) {
        return "【售后风险预警】" + typeName(alert.getType()) + " "
            + StringUtils.defaultIfBlank(alert.getTargetName(), String.valueOf(alert.getTargetId()))
            + " 已触发 " + alert.getTriggerCount() + " 次成功领奖后退货，请及时核实处理：" + url;
    }

    private Map<String, String> params(QrcodeRiskAlert alert, String url) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("typeName", typeName(alert.getType()));
        params.put("targetName", StringUtils.defaultIfBlank(alert.getTargetName(),
            String.valueOf(alert.getTargetId())));
        params.put("count", String.valueOf(alert.getTriggerCount()));
        params.put("url", url);
        params.put("content", content(alert, url));
        return params;
    }

    private String typeName(String type) {
        return switch (type) {
            case QrcodeRiskAlert.TYPE_CODE -> "溯源码";
            case QrcodeRiskAlert.TYPE_STAFF -> "店员";
            case QrcodeRiskAlert.TYPE_STORE -> "门店";
            default -> "售后";
        };
    }

    private String target(QrcodeRiskRecipient recipient, String channel) {
        return switch (channel) {
            case QrcodeRiskAlert.CHANNEL_IN_APP -> StringUtils.isBlank(recipient.getPrincipalType())
                || recipient.getPrincipalId() == null ? null
                : recipient.getPrincipalType() + ":" + recipient.getPrincipalId();
            case QrcodeRiskAlert.CHANNEL_WECOM -> recipient.getWecomUserid();
            case QrcodeRiskAlert.CHANNEL_WECHAT_MP -> recipient.getMpOpenid();
            case QrcodeRiskAlert.CHANNEL_SMS -> recipient.getPhone();
            case QrcodeRiskAlert.CHANNEL_MP_SUBSCRIBE -> StringUtils.isBlank(recipient.getPrincipalType())
                || recipient.getPrincipalId() == null ? null
                : recipient.getPrincipalType() + ":" + recipient.getPrincipalId();
            default -> null;
        };
    }

    private String relativeLink(String url) {
        if (StringUtils.isBlank(url)) {
            return null;
        }
        try {
            java.net.URI uri = java.net.URI.create(url);
            String path = uri.getPath();
            if (StringUtils.isNotBlank(uri.getQuery())) {
                path += "?" + uri.getQuery();
            }
            return NotifyLinkPolicy.sanitize(path);
        } catch (Exception e) {
            return null;
        }
    }

    private String handleUrl(String rawToken) {
        String base = integrationProperties.getQrcode().getClaimBaseUrl();
        if (StringUtils.isBlank(base)) {
            throw new ServiceException("未配置领奖页面基址，无法生成风险处理链接");
        }
        int apiIndex = base.indexOf("/fawrs/qrcode/");
        String root = apiIndex >= 0 ? base.substring(0, apiIndex) : StringUtils.removeEnd(base, "/");
        return root + "/fawrs/risk/handle/" + rawToken;
    }

    private String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }
}
