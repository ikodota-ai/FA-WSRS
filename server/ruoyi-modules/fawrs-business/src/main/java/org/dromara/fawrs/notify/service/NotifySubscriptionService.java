package org.dromara.fawrs.notify.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.notify.catalog.NotifyOwnerScope;
import org.dromara.fawrs.notify.catalog.NotifySceneCatalog;
import org.dromara.fawrs.notify.catalog.NotifySceneDefinition;
import org.dromara.fawrs.notify.domain.NotifyReceiver;
import org.dromara.fawrs.notify.domain.NotifySubscription;
import org.dromara.fawrs.notify.mapper.NotifyReceiverMapper;
import org.dromara.fawrs.notify.mapper.NotifySubscriptionMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class NotifySubscriptionService {

    private final NotifySubscriptionMapper subscriptionMapper;
    private final NotifyReceiverMapper receiverMapper;
    private final NotifySceneCatalog catalog;

    public List<SubscriptionView> listViews(Long receiverId) {
        return TenantHelper.ignore(() -> subscriptionMapper.selectList(
                new LambdaQueryWrapper<NotifySubscription>()
                    .eq(NotifySubscription::getReceiverId, receiverId)
                    .orderByAsc(NotifySubscription::getId)))
            .stream()
            .map(row -> new SubscriptionView(row.getScene(), Boolean.TRUE.equals(row.getEnabled()),
                new ArrayList<>(parseChannels(row.getChannels()))))
            .toList();
    }

    public Map<String, SubscriptionView> viewMap(Long receiverId) {
        Map<String, SubscriptionView> result = new LinkedHashMap<>();
        for (SubscriptionView view : listViews(receiverId)) {
            result.put(view.scene(), view);
        }
        return result;
    }

    public Set<String> enabledChannels(Long receiverId, String scene) {
        NotifySubscription row = TenantHelper.ignore(() -> subscriptionMapper.selectOne(
            new LambdaQueryWrapper<NotifySubscription>()
                .eq(NotifySubscription::getReceiverId, receiverId)
                .eq(NotifySubscription::getScene, scene)
                .last("limit 1")));
        if (row == null || !Boolean.TRUE.equals(row.getEnabled())) {
            if (row != null) {
                return Set.of();
            }
            return catalog.find(scene)
                .filter(definition -> definition.configurable())
                .filter(definition -> NotifyOwnerScope.SELF.equals(definition.ownerScope()))
                .map(definition -> Set.copyOf(definition.defaultChannels()))
                .orElse(Set.of());
        }
        return parseChannels(row.getChannels());
    }

    @Transactional(rollbackFor = Exception.class)
    public void replaceSceneSelections(NotifyReceiver receiver, List<SceneSelection> selections) {
        if (receiver == null || receiver.getId() == null) {
            throw new ServiceException("接收人尚未保存");
        }
        List<NotifySubscription> existing = TenantHelper.ignore(() -> subscriptionMapper.selectList(
            new LambdaQueryWrapper<NotifySubscription>()
                .eq(NotifySubscription::getReceiverId, receiver.getId())));
        LocalDateTime now = LocalDateTime.now();
        for (NotifySubscription row : existing) {
            if (Boolean.TRUE.equals(row.getEnabled())) {
                row.setEnabled(false);
                row.setUpdateTime(now);
                TenantHelper.ignore(() -> {
                    subscriptionMapper.updateById(row);
                });
            }
        }
        if (selections != null) {
            for (SceneSelection selection : selections) {
                upsert(receiver, selection, now);
            }
        }
        syncLegacyColumns(receiver);
    }

    @Transactional(rollbackFor = Exception.class)
    public void saveScene(NotifyReceiver receiver, SceneSelection selection) {
        if (receiver == null || receiver.getId() == null) {
            throw new ServiceException("接收人尚未保存");
        }
        upsert(receiver, selection, LocalDateTime.now());
        syncLegacyColumns(receiver);
    }

    private void upsert(NotifyReceiver receiver, SceneSelection selection, LocalDateTime now) {
        if (selection == null || StringUtils.isBlank(selection.scene())) {
            throw new ServiceException("通知场景不能为空");
        }
        NotifySceneDefinition definition = catalog.requireConfigurable(
            selection.scene(), receiver.getOwnerScope());
        boolean enabled = !Boolean.FALSE.equals(selection.enabled());
        Set<String> channels = selection.channels() == null ? Set.of()
            : new LinkedHashSet<>(selection.channels());
        if (enabled && channels.isEmpty()) {
            throw new ServiceException(definition.name() + "启用时至少选择一个通知通道");
        }
        if (!definition.receiverChannels().containsAll(channels)) {
            throw new ServiceException(definition.name() + "包含不支持的通知通道");
        }
        NotifySubscription row = TenantHelper.ignore(() -> subscriptionMapper.selectOne(
            new LambdaQueryWrapper<NotifySubscription>()
                .eq(NotifySubscription::getReceiverId, receiver.getId())
                .eq(NotifySubscription::getScene, selection.scene())
                .last("limit 1")));
        if (row == null) {
            row = new NotifySubscription();
            row.setTenantId(receiver.getTenantId());
            row.setReceiverId(receiver.getId());
            row.setScene(selection.scene());
            row.setCreateTime(now);
        }
        row.setEnabled(enabled);
        row.setChannels(String.join(",", channels));
        row.setUpdateTime(now);
        NotifySubscription savedRow = row;
        if (row.getId() == null) {
            TenantHelper.ignore(() -> {
                subscriptionMapper.insert(savedRow);
            });
        } else {
            TenantHelper.ignore(() -> {
                subscriptionMapper.updateById(savedRow);
            });
        }
    }

    private void syncLegacyColumns(NotifyReceiver receiver) {
        List<NotifySubscription> enabledRows = TenantHelper.ignore(() -> subscriptionMapper.selectList(
            new LambdaQueryWrapper<NotifySubscription>()
                .eq(NotifySubscription::getReceiverId, receiver.getId())
                .eq(NotifySubscription::getEnabled, true)
                .orderByAsc(NotifySubscription::getId)));
        Set<String> scenes = new LinkedHashSet<>();
        Set<String> channels = new LinkedHashSet<>();
        for (NotifySubscription row : enabledRows) {
            if (StringUtils.isNotBlank(row.getScene())) {
                scenes.add(row.getScene());
            }
            channels.addAll(parseChannels(row.getChannels()));
        }
        receiver.setScenes(String.join(",", scenes));
        receiver.setChannels(String.join(",", channels));
        receiver.setUpdateTime(LocalDateTime.now());
        TenantHelper.ignore(() -> {
            receiverMapper.updateById(receiver);
        });
    }

    private Set<String> parseChannels(String csv) {
        if (StringUtils.isBlank(csv)) {
            return Set.of();
        }
        return Arrays.stream(csv.split(","))
            .map(String::trim)
            .filter(StringUtils::isNotBlank)
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    public record SceneSelection(String scene, Boolean enabled, List<String> channels) {
    }

    public record SubscriptionView(String scene, boolean enabled, List<String> channels) {
    }
}
