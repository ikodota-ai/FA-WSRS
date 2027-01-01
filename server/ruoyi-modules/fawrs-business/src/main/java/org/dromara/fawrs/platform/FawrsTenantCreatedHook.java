package org.dromara.fawrs.platform;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.helper.DataPermissionHelper;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.billing.domain.TenantBillingConfig;
import org.dromara.fawrs.billing.mapper.TenantBillingConfigMapper;
import org.dromara.fawrs.billing.service.BillingParamService;
import org.dromara.fawrs.billing.service.BillingService;
import org.dromara.fawrs.identity.GlobalAccountService;
import org.dromara.fawrs.subscription.BillingMode;
import org.dromara.fawrs.subscription.TenantSubscriptionService;
import org.dromara.fawrs.subscription.domain.TenantRenewalRecord;
import org.dromara.fawrs.subscription.mapper.TenantRenewalRecordMapper;
import org.dromara.system.domain.SysConfig;
import org.dromara.system.domain.SysTenant;
import org.dromara.system.domain.SysUser;
import org.dromara.system.domain.bo.SysTenantBo;
import org.dromara.system.mapper.SysConfigMapper;
import org.dromara.system.mapper.SysTenantMapper;
import org.dromara.system.mapper.SysUserMapper;
import org.dromara.system.service.TenantCreatedHook;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;

@Component
@RequiredArgsConstructor
public class FawrsTenantCreatedHook implements TenantCreatedHook {

    private static final String DEFAULT_TRIAL_DAYS_KEY = "fawrs.subscription.default-trial-days";

    private final SysUserMapper sysUserMapper;
    private final SysTenantMapper sysTenantMapper;
    private final SysConfigMapper sysConfigMapper;
    private final GlobalAccountService globalAccountService;
    private final TenantDefaultRoleService tenantDefaultRoleService;
    private final TenantBillingConfigMapper billingConfigMapper;
    private final TenantRenewalRecordMapper renewalRecordMapper;
    private final BillingParamService billingParamService;
    private final BillingService billingService;
    private final TenantSubscriptionService subscriptionService;

    @Override
    public void afterCreated(SysTenantBo bo, SysTenant tenant) {
        DataPermissionHelper.ignore(() -> TenantHelper.ignore(() -> {
            String tenantId = tenant.getTenantId();
            initializeAdminAccount(bo, tenantId);
            tenantDefaultRoleService.seedDefaults(tenantId);

            BillingMode mode = BillingMode.parse(bo.getBillingMode());
            TenantBillingConfig config = billingConfigMapper.selectOne(
                new LambdaQueryWrapper<TenantBillingConfig>()
                    .eq(TenantBillingConfig::getTenantId, tenantId));
            if (config == null) {
                config = initializeBillingConfig(bo, tenant, mode);
            }
            if (mode == BillingMode.ITEM) {
                billingService.ensureAccount(tenantId);
            }
            return null;
        }));
    }

    @Override
    public void afterStatusChanged(String tenantId, String status) {
        subscriptionService.markDisabledReason(tenantId, "1".equals(status) ? "MANUAL" : null);
    }

    private void initializeAdminAccount(SysTenantBo bo, String tenantId) {
        SysUser admin = sysUserMapper.selectOne(new LambdaQueryWrapper<SysUser>()
            .eq(SysUser::getTenantId, tenantId)
            .orderByAsc(SysUser::getUserId)
            .last("limit 1"));
        if (admin == null) {
            throw new ServiceException("开户后未查询到企业管理员");
        }
        String requested = StringUtils.blankToDefault(bo.getUsername(), "admin").trim();
        int at = requested.indexOf('@');
        String prefix = at > 0 ? requested.substring(0, at) : requested;
        String fullUsername = globalAccountService.tenantUsername(prefix, tenantId);
        if (!fullUsername.equals(admin.getUserName())) {
            globalAccountService.assertUsernameGloballyFree(fullUsername);
            SysUser update = new SysUser();
            update.setUserId(admin.getUserId());
            update.setUserName(fullUsername);
            update.setNickName(fullUsername);
            sysUserMapper.updateById(update);
        }
        bo.setUsername(fullUsername);
    }

    private TenantBillingConfig initializeBillingConfig(SysTenantBo bo, SysTenant tenant, BillingMode mode) {
        LocalDateTime now = LocalDateTime.now();
        BillingParamService.EffectiveParams defaults = billingParamService.resolve(tenant.getTenantId());
        TenantBillingConfig config = new TenantBillingConfig();
        config.setTenantId(tenant.getTenantId());
        config.setPricePerItem(defaults.pricePerItem());
        config.setOverdraftLimit(defaults.overdraftLimit());
        config.setBlockOnOverdraft(defaults.blockOnOverdraft() ? "1" : "0");
        config.setAlertThreshold(defaults.alertThreshold());
        config.setBillingMode(mode.name());
        config.setTrialUsed("1");
        config.setCreateTime(now);
        config.setUpdateTime(now);

        if (mode == BillingMode.PERIOD && bo.getExpireTime() == null) {
            int trialDays = bo.getTrialDays() == null ? defaultTrialDays() : bo.getTrialDays();
            if (trialDays < 0 || trialDays > 3650) {
                throw new ServiceException("试用天数须在 0~3650 之间");
            }
            if (trialDays == 0) {
                throw new ServiceException("包年/包月企业请填写试用天数或服务到期时间");
            }
            LocalDateTime trialEnd = now.plusDays(trialDays);
            config.setTrialStartTime(now);
            config.setTrialEndTime(trialEnd);
            billingConfigMapper.insert(config);

            SysTenant tenantUpdate = new SysTenant();
            tenantUpdate.setId(tenant.getId());
            tenantUpdate.setExpireTime(Date.from(trialEnd.atZone(ZoneId.systemDefault()).toInstant()));
            sysTenantMapper.updateById(tenantUpdate);
            bo.setExpireTime(tenantUpdate.getExpireTime());

            TenantRenewalRecord trial = new TenantRenewalRecord();
            trial.setTenantId(tenant.getTenantId());
            trial.setChangeType("TRIAL");
            trial.setMonths(0);
            trial.setPreviousExpireTime(null);
            trial.setNewExpireTime(trialEnd);
            trial.setAmountFen(0);
            trial.setOperatorName("SYSTEM");
            trial.setRemark("新企业自动试用 " + trialDays + " 天");
            trial.setCreateTime(now);
            renewalRecordMapper.insert(trial);
            return config;
        }

        billingConfigMapper.insert(config);
        return config;
    }

    private int defaultTrialDays() {
        SysConfig config = sysConfigMapper.selectOne(new LambdaQueryWrapper<SysConfig>()
            .eq(SysConfig::getTenantId, "000000")
            .eq(SysConfig::getConfigKey, DEFAULT_TRIAL_DAYS_KEY)
            .last("limit 1"));
        if (config == null || StringUtils.isBlank(config.getConfigValue())) {
            return 15;
        }
        try {
            return Integer.parseInt(config.getConfigValue().trim());
        } catch (NumberFormatException ex) {
            return 15;
        }
    }
}
