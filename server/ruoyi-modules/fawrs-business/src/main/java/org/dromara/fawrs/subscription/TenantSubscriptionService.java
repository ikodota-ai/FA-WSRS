package org.dromara.fawrs.subscription;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.billing.domain.TenantBillingConfig;
import org.dromara.fawrs.billing.mapper.TenantBillingConfigMapper;
import org.dromara.system.domain.SysTenant;
import org.dromara.system.mapper.SysTenantMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;

@Service
@RequiredArgsConstructor
public class TenantSubscriptionService {

    private final TenantBillingConfigMapper billingConfigMapper;
    private final SysTenantMapper sysTenantMapper;

    public SubscriptionView get(String tenantId) {
        return TenantHelper.ignore(() -> {
            SysTenant tenant = requireTenant(tenantId);
            TenantBillingConfig config = findConfig(tenantId);
            String mode = config == null || config.getBillingMode() == null
                ? BillingMode.ITEM.name() : config.getBillingMode();
            return new SubscriptionView(
                tenantId,
                tenant.getCompanyName(),
                mode,
                config == null ? "0" : config.getTrialUsed(),
                config == null ? null : config.getTrialStartTime(),
                config == null ? null : config.getTrialEndTime(),
                toLocalDateTime(tenant.getExpireTime()),
                tenant.getStatus(),
                config == null ? null : config.getDisabledReason()
            );
        });
    }

    public boolean isItemBilling(String tenantId) {
        return TenantHelper.ignore(() -> {
            TenantBillingConfig config = findConfig(tenantId);
            return config == null || BillingMode.ITEM == BillingMode.parse(config.getBillingMode());
        });
    }

    public TenantBillingConfig findConfig(String tenantId) {
        return billingConfigMapper.selectOne(new LambdaQueryWrapper<TenantBillingConfig>()
            .eq(TenantBillingConfig::getTenantId, tenantId));
    }

    public void markDisabledReason(String tenantId, String reason) {
        TenantHelper.ignore(() -> {
            TenantBillingConfig config = findConfig(tenantId);
            LocalDateTime now = LocalDateTime.now();
            if (config == null) {
                if (reason == null) {
                    return null;
                }
                config = new TenantBillingConfig();
                config.setTenantId(tenantId);
                config.setBillingMode(BillingMode.ITEM.name());
                config.setTrialUsed("1");
                config.setDisabledReason(reason);
                config.setCreateTime(now);
                config.setUpdateTime(now);
                billingConfigMapper.insert(config);
                return null;
            }
            billingConfigMapper.update(null, new LambdaUpdateWrapper<TenantBillingConfig>()
                .eq(TenantBillingConfig::getId, config.getId())
                .set(TenantBillingConfig::getUpdateTime, now)
                .set(TenantBillingConfig::getDisabledReason, reason));
            return null;
        });
    }

    public SysTenant requireTenant(String tenantId) {
        SysTenant tenant = sysTenantMapper.selectOne(new LambdaQueryWrapper<SysTenant>()
            .eq(SysTenant::getTenantId, tenantId));
        if (tenant == null) {
            throw new ServiceException("企业不存在：" + tenantId);
        }
        return tenant;
    }

    public static LocalDateTime toLocalDateTime(Date value) {
        return value == null ? null : LocalDateTime.ofInstant(value.toInstant(), ZoneId.systemDefault());
    }

    public record SubscriptionView(
        String tenantId,
        String companyName,
        String billingMode,
        String trialUsed,
        LocalDateTime trialStartTime,
        LocalDateTime trialEndTime,
        LocalDateTime expireTime,
        String status,
        String disabledReason
    ) {
    }
}
