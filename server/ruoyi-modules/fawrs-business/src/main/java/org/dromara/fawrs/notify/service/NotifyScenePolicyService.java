package org.dromara.fawrs.notify.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.notify.catalog.NotifyOwnerScope;
import org.dromara.fawrs.notify.catalog.NotifySceneCatalog;
import org.dromara.fawrs.notify.catalog.NotifySceneDefinition;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.domain.NotifyScenePolicy;
import org.dromara.fawrs.notify.mapper.NotifyLogMapper;
import org.dromara.fawrs.notify.mapper.NotifyScenePolicyMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class NotifyScenePolicyService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final Pattern DIGEST_TIME = Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d$");

    private final NotifyScenePolicyMapper policyMapper;
    private final NotifyLogMapper logMapper;
    private final NotifySceneCatalog catalog;

    public EffectivePolicy effective(String tenantId, String scene) {
        NotifySceneDefinition definition = catalog.find(scene)
            .orElseThrow(() -> new ServiceException("通知场景不存在", 400));
        NotifyScenePolicy row = TenantHelper.ignore(() -> policyMapper.selectOne(
            new LambdaQueryWrapper<NotifyScenePolicy>()
                .eq(NotifyScenePolicy::getTenantId, tenantId)
                .eq(NotifyScenePolicy::getScene, scene)
                .last("limit 1")));
        if (row == null) {
            return new EffectivePolicy(true, new LinkedHashSet<>(definition.allowedChannels()),
                defaultDigestTime(definition), null, false);
        }
        Set<String> allowed = Arrays.stream(StringUtils.defaultString(row.getAllowedChannels()).split(","))
            .map(String::trim)
            .filter(StringUtils::isNotBlank)
            .filter(definition.allowedChannels()::contains)
            .collect(Collectors.toCollection(LinkedHashSet::new));
        return new EffectivePolicy(!Boolean.FALSE.equals(row.getEnabled()), allowed,
            StringUtils.defaultIfBlank(row.getDigestTime(), defaultDigestTime(definition)),
            row.getSmsMonthlyLimit(), true);
    }

    public Set<String> filterChannels(String tenantId, String scene, Set<String> requested) {
        if (requested == null || requested.isEmpty()) {
            return Set.of();
        }
        NotifySceneDefinition definition = catalog.find(scene)
            .orElseThrow(() -> new ServiceException("通知场景不存在", 400));
        EffectivePolicy policy = effective(tenantId, scene);
        if (!policy.enabled()) {
            return Set.of();
        }
        Set<String> channels = requested.stream()
            .filter(definition.allowedChannels()::contains)
            .filter(policy.allowedChannels()::contains)
            .collect(Collectors.toCollection(LinkedHashSet::new));
        if (channels.contains("SMS") && !smsAllowed(tenantId, scene, policy.smsMonthlyLimit())) {
            channels.remove("SMS");
        }
        return channels;
    }

    @Transactional(rollbackFor = Exception.class)
    public void saveTenantPolicies(String tenantId, List<PolicySelection> selections) {
        if (selections == null) {
            throw new ServiceException("策略列表不能为空");
        }
        for (PolicySelection selection : selections) {
            if (selection == null || StringUtils.isBlank(selection.scene())) {
                throw new ServiceException("通知场景不能为空");
            }
            NotifySceneDefinition definition = catalog.requireConfigurable(selection.scene());
            boolean enabled = !Boolean.FALSE.equals(selection.enabled());
            Set<String> channels = normalizeChannels(selection.allowedChannels());
            if (enabled && channels.isEmpty()) {
                throw new ServiceException(definition.name() + "启用时至少选择一个通道");
            }
            if (!definition.allowedChannels().containsAll(channels)) {
                throw new ServiceException(definition.name() + "包含不支持的通知通道");
            }
            String digestTime = StringUtils.trimToNull(selection.digestTime());
            if (digestTime != null) {
                validateDigestTime(digestTime);
                if (!"DAILY".equals(definition.frequency())) {
                    throw new ServiceException(definition.name() + "不是日报场景，不能设置汇总时间");
                }
            }
            if (selection.smsMonthlyLimit() != null && selection.smsMonthlyLimit() < 0) {
                throw new ServiceException("短信月限额不能小于 0");
            }
            savePolicy(tenantId, selection, enabled, channels, digestTime);
        }
    }

    public void validateDigestTime(String value) {
        if (StringUtils.isBlank(value) || !DIGEST_TIME.matcher(value).matches()) {
            throw new ServiceException("汇总时间必须使用 HH:mm 格式");
        }
    }

    private void savePolicy(String tenantId, PolicySelection selection, boolean enabled,
                            Set<String> channels, String digestTime) {
        TenantHelper.ignore(() -> {
            NotifyScenePolicy row = policyMapper.selectOne(new LambdaQueryWrapper<NotifyScenePolicy>()
                .eq(NotifyScenePolicy::getTenantId, tenantId)
                .eq(NotifyScenePolicy::getScene, selection.scene())
                .last("limit 1"));
            LocalDateTime now = LocalDateTime.now();
            if (row == null) {
                row = new NotifyScenePolicy();
                row.setTenantId(tenantId);
                row.setScene(selection.scene());
                row.setCreateTime(now);
            }
            row.setEnabled(enabled);
            row.setAllowedChannels(String.join(",", channels));
            row.setDigestTime(digestTime);
            row.setSmsMonthlyLimit(selection.smsMonthlyLimit());
            row.setUpdateTime(now);
            if (row.getId() == null) {
                policyMapper.insert(row);
            } else {
                policyMapper.updateById(row);
            }
        });
    }

    private boolean smsAllowed(String tenantId, String scene, Integer monthlyLimit) {
        if (monthlyLimit == null) {
            return true;
        }
        if (monthlyLimit <= 0) {
            return false;
        }
        LocalDateTime monthStart = YearMonth.now(BUSINESS_ZONE).atDay(1).atStartOfDay();
        Long sent = TenantHelper.ignore(() -> logMapper.selectCount(new LambdaQueryWrapper<NotifyLog>()
            .eq(NotifyLog::getTenantId, tenantId)
            .eq(NotifyLog::getScene, scene)
            .eq(NotifyLog::getChannel, NotifyLog.CHANNEL_SMS)
            .ge(NotifyLog::getCreateTime, monthStart)));
        return sent == null || sent < monthlyLimit;
    }

    private Set<String> normalizeChannels(List<String> channels) {
        if (channels == null) {
            return new LinkedHashSet<>();
        }
        return channels.stream()
            .map(StringUtils::trimToNull)
            .filter(StringUtils::isNotBlank)
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private String defaultDigestTime(NotifySceneDefinition definition) {
        if (!"DAILY".equals(definition.frequency())) {
            return null;
        }
        if (NotifyOwnerScope.SELF.equals(definition.ownerScope())) {
            return "22:00";
        }
        if (NotifyOwnerScope.MERCHANT.equals(definition.ownerScope())
            || NotifyOwnerScope.STORE.equals(definition.ownerScope())) {
            return "21:30";
        }
        return null;
    }

    public record PolicySelection(String scene, Boolean enabled, List<String> allowedChannels,
                                  String digestTime, Integer smsMonthlyLimit) {
    }

    public record EffectivePolicy(boolean enabled, Set<String> allowedChannels,
                                  String digestTime, Integer smsMonthlyLimit, boolean explicit) {
    }
}
