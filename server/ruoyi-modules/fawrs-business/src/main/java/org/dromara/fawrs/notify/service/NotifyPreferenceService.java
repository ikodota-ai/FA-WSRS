package org.dromara.fawrs.notify.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.notify.catalog.NotifyOwnerScope;
import org.dromara.fawrs.notify.catalog.NotifySceneCatalog;
import org.dromara.fawrs.notify.catalog.NotifySceneDefinition;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.notify.domain.NotifyReceiver;
import org.dromara.fawrs.notify.mapper.NotifyReceiverMapper;
import org.dromara.fawrs.notify.service.NotifyScenePolicyService.EffectivePolicy;
import org.dromara.fawrs.notify.service.NotifySubscriptionService.SceneSelection;
import org.dromara.fawrs.notify.service.NotifySubscriptionService.SubscriptionView;
import org.dromara.fawrs.notify.service.NotifySubjectService.ManagedNotifySubject;
import org.dromara.fawrs.notify.service.NotifySubjectService.StoreOption;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class NotifyPreferenceService {

    private final NotifySubjectService subjectService;
    private final NotifyReceiverMapper receiverMapper;
    private final NotifySubscriptionService subscriptionService;
    private final NotifyScenePolicyService policyService;
    private final NotifyDirectoryService directoryService;
    private final MpSubscribeService mpSubscribeService;
    private final NotifySceneCatalog catalog;

    public StorePreferenceView storePreferences(StoreLoginUser user, Long storeId) {
        ManagedNotifySubject subject = subjectService.resolve(user, storeId);
        NotifyReceiver receiver = ensureReceiver(subject, false);
        enrichDirectoryContact(receiver, subject);
        Map<String, SubscriptionView> subscriptions = subscriptionService.viewMap(receiver.getId());
        List<ScenePreferenceView> scenes = new ArrayList<>();
        for (NotifySceneDefinition definition : catalog.forOwner(subject.ownerScope())) {
            if (!catalog.supportsPrincipal(definition, subject.principalType())) {
                continue;
            }
            scenes.add(toSceneView(subject, definition, subscriptions.get(definition.scene())));
        }
        return new StorePreferenceView(subject.ownerScope(), subject.ownerId(),
            subject.selectedStoreId(), subjectService.manageableStores(user), scenes);
    }

    @Transactional(rollbackFor = Exception.class)
    public StorePreferenceView saveStorePreference(StoreLoginUser user, SaveStorePreference command) {
        if (command == null || StringUtils.isBlank(command.scene())) {
            throw new ServiceException("通知场景不能为空");
        }
        ManagedNotifySubject subject = subjectService.resolve(user, command.storeId());
        NotifyReceiver receiver = ensureReceiver(subject, true);
        enrichDirectoryContact(receiver, subject);
        NotifySceneDefinition definition = catalog.requireConfigurable(
            command.scene(), subject.ownerScope());
        if (!catalog.supportsPrincipal(definition, subject.principalType())) {
            throw new ServiceException("该通知场景不适用于当前账号类型", 403);
        }
        boolean enabled = !Boolean.FALSE.equals(command.enabled());
        Set<String> requested = command.channels() == null ? Set.of()
            : new LinkedHashSet<>(command.channels());
        if (!definition.receiverChannels().containsAll(requested)) {
            throw new ServiceException(definition.name() + "包含不支持的通知通道");
        }
        if (enabled) {
            if (requested.isEmpty()) {
                throw new ServiceException(definition.name() + "启用时至少选择一个通知通道");
            }
            Set<String> allowed = policyService.filterChannels(
                subject.tenantId(), definition.scene(), requested);
            if (!allowed.containsAll(requested)) {
                throw new ServiceException("企业已停用该场景或部分通知通道，请刷新后选择可用通道");
            }
            if (requested.contains(NotifyReceiverService.NotifyLogChannels.MP_SUBSCRIBE)
                && !alreadyHasMpQuota(receiver, definition.scene())) {
                NotifyPrincipal principal = principal(subject);
                if (!mpSubscribeService.hasQuota(subject.tenantId(), principal, definition.scene())) {
                    throw new ServiceException("请先完成小程序订阅授权，再开启订阅消息");
                }
            }
        } else {
            requested = Set.of();
        }
        subscriptionService.saveScene(receiver,
            new SceneSelection(definition.scene(), enabled, new ArrayList<>(requested)));
        return storePreferences(user, command.storeId());
    }

    public List<SubscriptionView> tenantSubscriptions(String tenantId, Long receiverId) {
        NotifyReceiver receiver = requireTenantReceiver(tenantId, receiverId);
        return subscriptionService.listViews(receiver.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void saveTenantSubscriptions(String tenantId, Long receiverId,
                                        List<SceneSelection> selections) {
        NotifyReceiver receiver = requireTenantReceiver(tenantId, receiverId);
        subscriptionService.replaceSceneSelections(receiver, selections);
    }

    private NotifyReceiver requireTenantReceiver(String tenantId, Long receiverId) {
        if (receiverId == null) {
            throw new ServiceException("接收人不能为空");
        }
        NotifyReceiver receiver = TenantHelper.ignore(() -> receiverMapper.selectOne(
            new LambdaQueryWrapper<NotifyReceiver>()
                .eq(NotifyReceiver::getId, receiverId)
                .eq(NotifyReceiver::getTenantId, tenantId)
                .last("limit 1")));
        if (receiver == null) {
            throw new ServiceException("接收人不存在", 404);
        }
        if (!NotifyOwnerScope.TENANT.equals(receiver.getOwnerScope())) {
            throw new ServiceException("该接收人由对应商家、门店或员工自行管理", 403);
        }
        return receiver;
    }

    private NotifyReceiver ensureReceiver(ManagedNotifySubject subject, boolean repairOwnership) {
        NotifyReceiver receiver = TenantHelper.ignore(() -> receiverMapper.selectOne(
            new LambdaQueryWrapper<NotifyReceiver>()
                .eq(NotifyReceiver::getTenantId, subject.tenantId())
                .eq(NotifyReceiver::getOwnerScope, subject.ownerScope())
                .eq(NotifyReceiver::getPrincipalType, subject.principalType())
                .eq(NotifyReceiver::getPrincipalId, subject.principalId())
                .orderByAsc(NotifyReceiver::getId)
                .last("limit 1")));
        LocalDateTime now = LocalDateTime.now();
        if (receiver == null) {
            receiver = new NotifyReceiver();
            receiver.setTenantId(subject.tenantId());
            receiver.setOwnerScope(subject.ownerScope());
            receiver.setOwnerId(subject.ownerId());
            receiver.setPrincipalType(subject.principalType());
            receiver.setPrincipalId(subject.principalId());
            receiver.setName(StringUtils.defaultIfBlank(subject.displayName(), "通知接收人"));
            receiver.setChannels(NotifyReceiverService.NotifyLogChannels.IN_APP);
            receiver.setScenes("");
            receiver.setStatus("0");
            receiver.setCreateTime(now);
            receiver.setUpdateTime(now);
            NotifyReceiver created = receiver;
            TenantHelper.ignore(() -> receiverMapper.insert(created));
            return receiver;
        }
        if (repairOwnership && (!subject.ownerScope().equals(receiver.getOwnerScope())
            || !java.util.Objects.equals(subject.ownerId(), receiver.getOwnerId()))) {
            receiver.setOwnerScope(subject.ownerScope());
            receiver.setOwnerId(subject.ownerId());
            receiver.setUpdateTime(now);
            NotifyReceiver updated = receiver;
            TenantHelper.ignore(() -> receiverMapper.updateById(updated));
        }
        return receiver;
    }

    private void enrichDirectoryContact(NotifyReceiver receiver, ManagedNotifySubject subject) {
        if (!NotifyPrincipal.MERCHANT.equals(subject.principalType())
            && !NotifyPrincipal.STORE.equals(subject.principalType())) {
            return;
        }
        NotifyDirectoryService.ResolvedPrincipal principal = directoryService.resolve(
            subject.tenantId(), subject.principalType(), subject.principalId());
        if (principal == null) {
            return;
        }
        if (StringUtils.isBlank(receiver.getName())) {
            receiver.setName(principal.name());
        }
        if (StringUtils.isBlank(receiver.getPhone()) && StringUtils.isNotBlank(principal.phone())) {
            receiver.setPhone(principal.phone());
        }
    }

    private ScenePreferenceView toSceneView(ManagedNotifySubject subject,
                                            NotifySceneDefinition definition,
                                            SubscriptionView subscription) {
        String tenantId = subject.tenantId();
        EffectivePolicy policy = policyService.effective(tenantId, definition.scene());
        boolean configurable = definition.configurable();
        Set<String> policyChannels = policy.enabled()
            ? policy.allowedChannels() : Set.of();
        List<String> allowed = configurable
            ? definition.receiverChannels().stream()
                .filter(policyChannels::contains)
                .toList()
            : List.of();
        boolean missingPersonalDefault = subscription == null
            && NotifyOwnerScope.SELF.equals(definition.ownerScope());
        boolean subscribed = subscription == null
            ? missingPersonalDefault
            : subscription.enabled();
        List<String> selectedChannels = subscription == null
            ? definition.defaultChannels()
            : subscription.channels();
        List<String> channels = !configurable || !policy.enabled() || !subscribed
            ? List.of()
            : selectedChannels.stream()
                .filter(allowed::contains)
                .toList();
        boolean enabled = configurable && policy.enabled() && subscribed;
        boolean mpAuthorized = false;
        if (configurable && allowed.contains(NotifyReceiverService.NotifyLogChannels.MP_SUBSCRIBE)) {
            try {
                mpAuthorized = mpSubscribeService.hasQuota(tenantId, principal(subject), definition.scene());
            } catch (Exception ignored) {
                mpAuthorized = false;
            }
        }
        return new ScenePreferenceView(definition.scene(), definition.name(),
            definition.description(), definition.ownerScope(), definition.frequency(),
            configurable, enabled, channels, allowed, policy.digestTime(), mpAuthorized);
    }

    private boolean alreadyHasMpQuota(NotifyReceiver receiver, String scene) {
        SubscriptionView previous = subscriptionService.viewMap(receiver.getId()).get(scene);
        return previous != null && previous.enabled()
            && previous.channels().contains(NotifyReceiverService.NotifyLogChannels.MP_SUBSCRIBE);
    }

    private NotifyPrincipal principal(ManagedNotifySubject subject) {
        return new NotifyPrincipal(subject.tenantId(), subject.principalType(),
            subject.principalId(), subject.displayName());
    }

    public record SaveStorePreference(Long storeId, String scene, Boolean enabled,
                                      List<String> channels) {
    }

    public record ScenePreferenceView(String scene, String name, String description,
                                      String ownerScope, String frequency, boolean configurable,
                                      boolean enabled, List<String> channels,
                                      List<String> allowedChannels, String digestTime,
                                      boolean mpAuthorized) {
    }

    public record StorePreferenceView(String ownerScope, Long ownerId, Long selectedStoreId,
                                      List<StoreOption> stores, List<ScenePreferenceView> scenes) {
    }
}
