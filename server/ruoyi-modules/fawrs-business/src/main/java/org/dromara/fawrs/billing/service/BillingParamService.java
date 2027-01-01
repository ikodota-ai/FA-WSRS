package org.dromara.fawrs.billing.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.billing.domain.FawrsPlatformConfig;
import org.dromara.fawrs.billing.domain.TenantBillingConfig;
import org.dromara.fawrs.billing.mapper.FawrsPlatformConfigMapper;
import org.dromara.fawrs.billing.mapper.TenantBillingConfigMapper;
import org.dromara.fawrs.subscription.TenantSubscriptionService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 计费参数体系：平台默认值（fawrs_platform_config）+ 租户覆盖（平台代管）+ 阈值租户自调（范围内）
 * 生效优先级：租户覆盖 > 平台默认
 */
@Service
@RequiredArgsConstructor
public class BillingParamService {

    public static final String KEY_PRICE = "billing.default.price_per_item";
    public static final String KEY_OVERDRAFT = "billing.default.overdraft_limit";
    public static final String KEY_BLOCK = "billing.default.block_on_overdraft";
    public static final String KEY_THRESHOLD = "billing.default.alert_threshold";
    public static final String KEY_THRESHOLD_MIN = "billing.threshold.min";
    public static final String KEY_THRESHOLD_MAX = "billing.threshold.max";

    private final TenantBillingConfigMapper tenantBillingConfigMapper;
    private final TenantSubscriptionService tenantSubscriptionService;
    private final FawrsPlatformConfigMapper platformConfigMapper;
    private final BillingService billingService;

    /**
     * 生效参数视图
     */
    public record EffectiveParams(BigDecimal pricePerItem, int overdraftLimit, boolean blockOnOverdraft,
                                  int alertThreshold, int thresholdMin, int thresholdMax) {
    }

    /**
     * 解析租户生效参数（租户覆盖优先，缺省回落平台默认）
     */
    public EffectiveParams resolve(String tenantId) {
        return TenantHelper.ignore(() -> doResolve(tenantId));
    }

    private EffectiveParams doResolve(String tenantId) {
        TenantBillingConfig config = tenantBillingConfigMapper.selectOne(new LambdaQueryWrapper<TenantBillingConfig>()
            .eq(TenantBillingConfig::getTenantId, tenantId));
        BigDecimal price = config != null && config.getPricePerItem() != null
            ? config.getPricePerItem() : new BigDecimal(platformValue(KEY_PRICE, "0.05"));
        int overdraft = config != null && config.getOverdraftLimit() != null
            ? config.getOverdraftLimit() : Integer.parseInt(platformValue(KEY_OVERDRAFT, "0"));
        boolean block = config != null && config.getBlockOnOverdraft() != null
            ? "1".equals(config.getBlockOnOverdraft()) : "1".equals(platformValue(KEY_BLOCK, "0"));
        int threshold = config != null && config.getAlertThreshold() != null
            ? config.getAlertThreshold() : Integer.parseInt(platformValue(KEY_THRESHOLD, "100"));
        int thresholdMin = Integer.parseInt(platformValue(KEY_THRESHOLD_MIN, "50"));
        int thresholdMax = Integer.parseInt(platformValue(KEY_THRESHOLD_MAX, "500"));
        return new EffectiveParams(price, overdraft, block, threshold, thresholdMin, thresholdMax);
    }

    /**
     * 欠费拦截断言（报销售提交前调用；默认只提醒不中断）
     */
    public void assertSubmittable(String tenantId) {
        if (!tenantSubscriptionService.isItemBilling(tenantId)) {
            return;
        }
        EffectiveParams params = resolve(tenantId);
        if (!params.blockOnOverdraft()) {
            return;
        }
        int balance = billingService.balance(tenantId);
        if (balance < -params.overdraftLimit()) {
            throw new ServiceException("计费余额不足（余额 " + balance + " 件，已超欠费额度），暂停门店上报，请先充值");
        }
    }

    public boolean isItemBilling(String tenantId) {
        return tenantSubscriptionService.isItemBilling(tenantId);
    }

    /**
     * 平台代管：保存租户计费参数（upsert）
     */
    public void saveTenantConfig(TenantBillingConfig config) {
        TenantHelper.ignore(() -> doSaveTenantConfig(config));
    }

    private void doSaveTenantConfig(TenantBillingConfig config) {
        TenantBillingConfig exist = tenantBillingConfigMapper.selectOne(new LambdaQueryWrapper<TenantBillingConfig>()
            .eq(TenantBillingConfig::getTenantId, config.getTenantId()));
        if (exist == null) {
            config.setCreateTime(LocalDateTime.now());
            tenantBillingConfigMapper.insert(config);
        } else {
            config.setId(exist.getId());
            config.setUpdateTime(LocalDateTime.now());
            tenantBillingConfigMapper.updateById(config);
        }
    }

    /**
     * 租户自调提醒阈值（必须在平台给定范围内）
     */
    public void updateThreshold(String tenantId, int threshold) {
        TenantHelper.ignore(() -> doUpdateThreshold(tenantId, threshold));
    }

    private void doUpdateThreshold(String tenantId, int threshold) {
        EffectiveParams params = resolve(tenantId);
        if (threshold < params.thresholdMin() || threshold > params.thresholdMax()) {
            throw new ServiceException("提醒阈值须在 " + params.thresholdMin() + " ~ " + params.thresholdMax() + " 件之间");
        }
        TenantBillingConfig config = tenantBillingConfigMapper.selectOne(new LambdaQueryWrapper<TenantBillingConfig>()
            .eq(TenantBillingConfig::getTenantId, tenantId));
        if (config == null) {
            config = new TenantBillingConfig();
            config.setTenantId(tenantId);
            config.setAlertThreshold(threshold);
            config.setCreateTime(LocalDateTime.now());
            tenantBillingConfigMapper.insert(config);
        } else {
            config.setAlertThreshold(threshold);
            config.setUpdateTime(LocalDateTime.now());
            tenantBillingConfigMapper.updateById(config);
        }
    }

    /**
     * 平台配置读取（缺省值兜底）
     */
    public String platformValue(String key, String defaultValue) {
        return TenantHelper.ignore(() -> {
            FawrsPlatformConfig config = platformConfigMapper.selectById(key);
            return config == null || config.getConfigValue() == null ? defaultValue : config.getConfigValue();
        });
    }

    private String doPlatformValue(String key, String defaultValue) {
        FawrsPlatformConfig config = platformConfigMapper.selectById(key);
        return config == null || config.getConfigValue() == null ? defaultValue : config.getConfigValue();
    }
}
