package org.dromara.fawrs.notify.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.notify.catalog.NotifyOwnerScope;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.notify.domain.NotifyReceiver;
import org.dromara.fawrs.notify.mapper.NotifyLogMapper;
import org.dromara.fawrs.notify.mapper.NotifyReceiverMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class NotifyPersonalService {

    private final NotifyReceiverMapper receiverMapper;
    private final NotifySubscriptionService subscriptionService;
    private final NotifyScenePolicyService policyService;
    private final NotifyDeliveryService deliveryService;
    private final NotifyLogMapper logMapper;

    public void notifySalesperson(String tenantId, Long salespersonId, String salespersonName,
                                  String scene, String title, String content,
                                  String bizId, String link) {
        notifyPerson(tenantId, NotifyPrincipal.SALESPERSON, salespersonId, salespersonName,
            scene, title, content, bizId, link);
    }

    public void notifyEmployee(String tenantId, Long userId, String userName,
                               String scene, String title, String content,
                               String bizId, String link) {
        notifyPerson(tenantId, NotifyPrincipal.SYS_USER, userId, userName,
            scene, title, content, bizId, link);
    }

    private void notifyPerson(String tenantId, String principalType, Long principalId,
                              String displayName, String scene, String title, String content,
                              String bizId, String link) {
        if (StringUtils.isBlank(tenantId) || principalId == null) {
            throw new ServiceException("个人通知缺少租户或接收人身份");
        }
        NotifyReceiver receiver = ensureSalespersonReceiver(
            tenantId, principalType, principalId, displayName);
        Set<String> channels = subscriptionService.enabledChannels(receiver.getId(), scene);
        if (channels.isEmpty()) {
            return;
        }
        channels = policyService.filterChannels(tenantId, scene, channels);
        if (channels.isEmpty()) {
            return;
        }
        if (StringUtils.isNotBlank(bizId)) {
            Set<String> attempted = TenantHelper.ignore(() -> logMapper.selectList(
                    new LambdaQueryWrapper<NotifyLog>()
                        .eq(NotifyLog::getTenantId, tenantId)
                        .eq(NotifyLog::getScene, scene)
                        .eq(NotifyLog::getPrincipalType, principalType)
                        .eq(NotifyLog::getPrincipalId, principalId)
                        .eq(NotifyLog::getBizId, bizId)))
                .stream()
                .map(NotifyLog::getChannel)
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.toSet());
            channels = channels.stream()
                .filter(channel -> !attempted.contains(channel))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        }
        if (channels.isEmpty()) {
            return;
        }
        deliveryService.deliverChannels(tenantId, receiver, IdWorker.getIdStr(),
            title, content, scene, bizId, link, channels);
    }

    private NotifyReceiver ensureSalespersonReceiver(String tenantId, String principalType,
                                                       Long principalId, String displayName) {
        NotifyReceiver existing = TenantHelper.ignore(() -> receiverMapper.selectOne(
            new LambdaQueryWrapper<NotifyReceiver>()
                .eq(NotifyReceiver::getTenantId, tenantId)
                .eq(NotifyReceiver::getOwnerScope, NotifyOwnerScope.SELF)
                .eq(NotifyReceiver::getOwnerId, principalId)
                .eq(NotifyReceiver::getPrincipalType, principalType)
                .eq(NotifyReceiver::getPrincipalId, principalId)
                .last("limit 1")));
        if (existing != null) {
            return existing;
        }
        LocalDateTime now = LocalDateTime.now();
        NotifyReceiver receiver = new NotifyReceiver();
        receiver.setTenantId(tenantId);
        receiver.setOwnerScope(NotifyOwnerScope.SELF);
        receiver.setOwnerId(principalId);
        receiver.setPrincipalType(principalType);
        receiver.setPrincipalId(principalId);
        receiver.setName(StringUtils.defaultIfBlank(displayName, "通知接收人"));
        receiver.setChannels(NotifyReceiverService.NotifyLogChannels.IN_APP);
        receiver.setScenes("");
        receiver.setStatus("0");
        receiver.setCreateTime(now);
        receiver.setUpdateTime(now);
        TenantHelper.ignore(() -> receiverMapper.insert(receiver));
        return receiver;
    }
}
