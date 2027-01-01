package org.dromara.fawrs.notify.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.notify.catalog.NotifyOwnerScope;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.notify.domain.NotifyReceiver;
import org.dromara.fawrs.notify.mapper.NotifyLogMapper;
import org.dromara.fawrs.notify.mapper.NotifyReceiverMapper;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.qrcode.service.WeworkApiClient;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotifyDeliveryService {

    private final NotifyReceiverMapper receiverMapper;
    private final NotifyDirectoryService directoryService;
    private final NotifyInboxService inboxService;
    private final NotifyService notifyService;
    private final NotifyLogMapper logMapper;
    private final TenantWeworkConfigService weworkConfigService;
    private final WeworkApiClient weworkApiClient;
    private final MpSubscribeService mpSubscribeService;

    public Map<String, Object> sendManual(String tenantId, List<Long> receiverIds,
                                         String title, String content, String link) {
        if (StringUtils.isBlank(title)) {
            throw new ServiceException("通知标题不能为空");
        }
        if (StringUtils.isNotBlank(link) && NotifyLinkPolicy.sanitize(link) == null) {
            throw new ServiceException("通知链接只允许系统内相对路径");
        }
        List<NotifyReceiver> receivers = List.of();
        if (receiverIds != null && !receiverIds.isEmpty()) {
            receivers = TenantHelper.ignore(() -> receiverMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<NotifyReceiver>()
                    .eq(NotifyReceiver::getTenantId, tenantId)
                    .eq(NotifyReceiver::getOwnerScope, NotifyOwnerScope.TENANT)
                    .in(NotifyReceiver::getId, receiverIds)));
            if (receivers.size() != receiverIds.stream().distinct().count()) {
                throw new ServiceException("部分接收人不存在或不属于当前企业");
            }
        }
        String batchNo = IdWorker.getIdStr();
        int success = 0;
        int failed = 0;
        for (NotifyReceiver receiver : receivers) {
            List<NotifyLog> results = deliver(tenantId, receiver, batchNo, title, content,
                "manual", null, link);
            for (NotifyLog result : results) {
                if (NotifyLog.STATUS_SUCCESS.equals(result.getStatus())) {
                    success++;
                } else {
                    failed++;
                }
            }
        }
        return Map.of("batchNo", batchNo, "success", success, "failed", failed);
    }

    public List<NotifyLog> deliver(String tenantId, NotifyReceiver receiver, String batchNo,
                                   String title, String content, String bizType, String bizId,
                                   String link) {
        if (receiver == null) {
            throw new ServiceException("接收人不能为空");
        }
        return deliverChannels(tenantId, receiver, batchNo, title, content, bizType, bizId, link,
            Arrays.stream(StringUtils.defaultString(receiver.getChannels()).split(","))
                .map(String::trim)
                .filter(StringUtils::isNotBlank)
                .toList());
    }

    public List<NotifyLog> deliverChannels(String tenantId, NotifyReceiver receiver, String batchNo,
                                           String title, String content, String bizType, String bizId,
                                           String link, Collection<String> channels) {
        if (receiver == null) {
            throw new ServiceException("接收人不能为空");
        }
        refreshBoundTargets(tenantId, receiver);
        Map<String, String> params = params(title, content, link);
        if (channels == null || channels.isEmpty()) {
            return List.of();
        }
        return new LinkedHashSet<>(channels).stream()
            .filter(StringUtils::isNotBlank)
            .map(channel -> deliverChannel(tenantId, receiver, batchNo, title, content,
                bizType, bizId, link, channel, params))
            .toList();
    }

    private NotifyLog deliverChannel(String tenantId, NotifyReceiver receiver, String batchNo,
                                     String title, String content, String bizType, String bizId,
                                     String link, String channel, Map<String, String> params) {
        NotifyLog row = newLog(tenantId, receiver, batchNo, title, content, bizType, bizId, link, channel);
        try {
            switch (channel) {
                case NotifyReceiverService.NotifyLogChannels.IN_APP -> {
                    NotifyPrincipal principal = principal(receiver);
                    NotifyLog inserted = inboxService.createInApp(principal,
                        new NotifyInboxService.InAppMessage(batchNo, title, content, bizType, bizId, link));
                    row.setId(inserted.getId());
                    row.setStatus(NotifyLog.STATUS_SUCCESS);
                }
                case NotifyReceiverService.NotifyLogChannels.WECOM -> {
                    TenantWeworkConfig config = weworkConfigService.getByTenant(tenantId);
                    if (config == null || StringUtils.isAnyBlank(config.getCorpId(),
                        config.getCorpSecretEnc(), config.getAgentId())) {
                        throw new ServiceException("企微基础应用凭证未配置完整");
                    }
                    if (StringUtils.isBlank(receiver.getWecomUserid())) {
                        throw new ServiceException("未配置企微成员 userid");
                    }
                    weworkApiClient.sendApplicationText(config, receiver.getWecomUserid(),
                        StringUtils.defaultIfBlank(content, title));
                    row.setStatus(NotifyLog.STATUS_SUCCESS);
                    row.setUpdateTime(LocalDateTime.now());
                    insertLog(row);
                }
                case NotifyReceiverService.NotifyLogChannels.WECHAT_MP -> {
                    row.setTarget(receiver.getMpOpenid());
                    return notifyService.sendDirect(row, params);
                }
                case NotifyReceiverService.NotifyLogChannels.SMS -> {
                    row.setTarget(receiver.getPhone());
                    return notifyService.sendDirect(row, params);
                }
                case NotifyReceiverService.NotifyLogChannels.MP_SUBSCRIBE -> {
                    row.setTarget(receiver.getPrincipalType() + ":" + receiver.getPrincipalId());
                    return mpSubscribeService.send(row, params);
                }
                default -> throw new ServiceException("不支持的通知通道：" + channel);
            }
        } catch (Exception e) {
            row.setStatus(NotifyLog.STATUS_FAIL);
            row.setError(StringUtils.substring(e.getMessage(), 0, 500));
            row.setUpdateTime(LocalDateTime.now());
            if (NotifyReceiverService.NotifyLogChannels.WECOM.equals(channel)) {
                insertLog(row);
            } else if (NotifyReceiverService.NotifyLogChannels.IN_APP.equals(channel)) {
                insertLog(row);
            } else {
                log.warn("[NOTIFY] 通道投递异常 tenant={} channel={}: {}", tenantId, channel, e.getMessage());
            }
        }
        return row;
    }

    private void refreshBoundTargets(String tenantId, NotifyReceiver receiver) {
        if (StringUtils.isBlank(receiver.getPrincipalType()) || receiver.getPrincipalId() == null) {
            return;
        }
        NotifyDirectoryService.ResolvedPrincipal principal = directoryService.resolve(
            tenantId, receiver.getPrincipalType(), receiver.getPrincipalId());
        receiver.setName(principal.name());
        if (StringUtils.isNotBlank(principal.phone())) {
            receiver.setPhone(principal.phone());
        }
        if (StringUtils.isNotBlank(principal.wecomUserid())) {
            receiver.setWecomUserid(principal.wecomUserid());
        }
    }

    private NotifyPrincipal principal(NotifyReceiver receiver) {
        return new NotifyPrincipal(receiver.getTenantId(), receiver.getPrincipalType(),
            receiver.getPrincipalId(), receiver.getName());
    }

    private NotifyLog newLog(String tenantId, NotifyReceiver receiver, String batchNo,
                             String title, String content, String bizType, String bizId,
                             String link, String channel) {
        NotifyLog row = new NotifyLog();
        row.setBatchNo(batchNo);
        row.setTenantId(tenantId);
        row.setScene(StringUtils.defaultIfBlank(bizType, "manual"));
        row.setChannel(channel);
        row.setTarget(target(receiver, channel));
        row.setPrincipalType(receiver.getPrincipalType());
        row.setPrincipalId(receiver.getPrincipalId());
        row.setRecipientName(receiver.getName());
        row.setTitle(title);
        row.setContent(content);
        row.setBizType(bizType);
        row.setBizId(bizId);
        row.setLink(link);
        row.setStatus(NotifyLog.STATUS_SUCCESS);
        row.setRetryCount(0);
        row.setCreateTime(LocalDateTime.now());
        row.setUpdateTime(LocalDateTime.now());
        return row;
    }

    private String target(NotifyReceiver receiver, String channel) {
        return switch (channel) {
            case NotifyReceiverService.NotifyLogChannels.WECOM -> receiver.getWecomUserid();
            case NotifyReceiverService.NotifyLogChannels.WECHAT_MP -> receiver.getMpOpenid();
            case NotifyReceiverService.NotifyLogChannels.SMS -> receiver.getPhone();
            default -> receiver.getPrincipalType() == null ? "-"
                : receiver.getPrincipalType() + ":" + receiver.getPrincipalId();
        };
    }

    private Map<String, String> params(String title, String content, String link) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("title", StringUtils.defaultString(title));
        params.put("content", StringUtils.defaultString(content));
        params.put("url", StringUtils.defaultString(link));
        return params;
    }

    private void insertLog(NotifyLog row) {
        TenantHelper.ignore(() -> {
            logMapper.insert(row);
            return row;
        });
    }
}
