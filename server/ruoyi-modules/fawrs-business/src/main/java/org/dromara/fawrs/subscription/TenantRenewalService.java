package org.dromara.fawrs.subscription;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.constant.SystemConstants;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.billing.domain.TenantBillingConfig;
import org.dromara.fawrs.billing.mapper.TenantBillingConfigMapper;
import org.dromara.fawrs.billing.service.BillingService;
import org.dromara.fawrs.subscription.domain.TenantRenewalRecord;
import org.dromara.fawrs.subscription.mapper.TenantRenewalRecordMapper;
import org.dromara.system.domain.SysTenant;
import org.dromara.system.domain.bo.SysTenantBo;
import org.dromara.system.service.ISysTenantService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class TenantRenewalService {

    private final TenantSubscriptionService subscriptionService;
    private final TenantRenewalRecordMapper renewalRecordMapper;
    private final TenantBillingConfigMapper billingConfigMapper;
    private final ISysTenantService sysTenantService;
    private final BillingService billingService;

    @Transactional(rollbackFor = Exception.class)
    public TenantRenewalRecord renew(RenewCommand command) {
        return TenantHelper.ignore(() -> doRenew(command));
    }

    private TenantRenewalRecord doRenew(RenewCommand command) {
        if (command == null || StringUtils.isBlank(command.getTenantId())) {
            throw new ServiceException("企业编号不能为空");
        }
        if (StringUtils.isNotBlank(command.getOrderNo())) {
            TenantRenewalRecord existing = renewalRecordMapper.selectOne(
                new LambdaQueryWrapper<TenantRenewalRecord>()
                    .eq(TenantRenewalRecord::getOrderNo, command.getOrderNo()));
            if (existing != null) {
                if (!existing.getTenantId().equals(command.getTenantId())) {
                    throw new ServiceException("续费订单号与企业不匹配");
                }
                return existing;
            }
        }

        SysTenant tenant = subscriptionService.requireTenant(command.getTenantId());
        TenantBillingConfig config = subscriptionService.findConfig(command.getTenantId());
        BillingMode previousMode = config == null || StringUtils.isBlank(config.getBillingMode())
            ? BillingMode.ITEM : BillingMode.parse(config.getBillingMode());
        BillingMode newMode = resolveRequestedMode(command.getBillingMode(), previousMode);
        boolean modeChanged = previousMode != newMode;
        boolean adjustExpiry = !Boolean.FALSE.equals(command.getAdjustExpiry());
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime previousExpiry = TenantSubscriptionService.toLocalDateTime(tenant.getExpireTime());
        int months = adjustExpiry && command.getMonths() != null ? command.getMonths() : 0;
        LocalDateTime newExpiry = previousExpiry;
        if (adjustExpiry) {
            newExpiry = command.getNewExpireTime();
            if (newExpiry == null) {
                newExpiry = SubscriptionTermPolicy.nextExpiry(previousExpiry, now, months);
            }
        }

        boolean expiredDisabled = config != null && "EXPIRED".equals(config.getDisabledReason());
        boolean manualDisabled = config != null && "MANUAL".equals(config.getDisabledReason());
        boolean explicitManualRestore = manualDisabled && Boolean.TRUE.equals(command.getRestoreManual());
        boolean restore = adjustExpiry && !Boolean.FALSE.equals(command.getRestoreStatus())
            && (expiredDisabled || explicitManualRestore);

        if (adjustExpiry || restore) {
            SysTenantBo tenantUpdate = new SysTenantBo();
            tenantUpdate.setId(tenant.getId());
            tenantUpdate.setTenantId(tenant.getTenantId());
            if (adjustExpiry) {
                tenantUpdate.setExpireTime(Date.from(newExpiry.atZone(ZoneId.systemDefault()).toInstant()));
            }
            if (restore) {
                tenantUpdate.setStatus(SystemConstants.NORMAL);
            }
            sysTenantService.updateByBo(tenantUpdate);
        }

        if (config != null) {
            LambdaUpdateWrapper<TenantBillingConfig> configUpdate = new LambdaUpdateWrapper<TenantBillingConfig>()
                .eq(TenantBillingConfig::getId, config.getId())
                .set(TenantBillingConfig::getUpdateTime, now);
            if (modeChanged) {
                configUpdate.set(TenantBillingConfig::getBillingMode, newMode.name());
            }
            if (restore) {
                configUpdate.set(TenantBillingConfig::getDisabledReason, null);
            }
            billingConfigMapper.update(null, configUpdate);
        } else {
            TenantBillingConfig newConfig = new TenantBillingConfig();
            newConfig.setTenantId(command.getTenantId());
            newConfig.setBillingMode(newMode.name());
            newConfig.setTrialUsed("1");
            newConfig.setCreateTime(now);
            newConfig.setUpdateTime(now);
            billingConfigMapper.insert(newConfig);
        }
        if (modeChanged && newMode == BillingMode.ITEM) {
            billingService.ensureAccount(command.getTenantId());
        }

        TenantRenewalRecord record = new TenantRenewalRecord();
        record.setTenantId(command.getTenantId());
        record.setChangeType(StringUtils.blankToDefault(command.getChangeType(), "OFFLINE"));
        record.setPlanId(command.getPlanId());
        record.setOrderNo(command.getOrderNo());
        record.setMonths(months);
        record.setPreviousExpireTime(previousExpiry);
        record.setNewExpireTime(newExpiry);
        record.setAmountFen(command.getAmountFen() == null ? 0 : command.getAmountFen());
        record.setPayChannel(command.getPayChannel());
        record.setOperatorName(command.getOperator());
        record.setRemark(buildRemark(command.getRemark(), previousMode, newMode, modeChanged));
        record.setCreateTime(now);
        renewalRecordMapper.insert(record);
        return record;
    }

    private BillingMode resolveRequestedMode(String requested, BillingMode current) {
        if (StringUtils.isBlank(requested)) {
            return current;
        }
        try {
            return BillingMode.valueOf(requested.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new ServiceException("计费方式仅支持 ITEM、PERIOD、NONE");
        }
    }

    private String buildRemark(String original, BillingMode previousMode, BillingMode newMode, boolean changed) {
        String prefix = changed ? "计费方式 " + previousMode + "->" + newMode : "";
        if (StringUtils.isBlank(prefix)) {
            return original;
        }
        String remark = StringUtils.isBlank(original) ? prefix : prefix + "；" + original.trim();
        return remark.length() <= 500 ? remark : remark.substring(0, 500);
    }

    public List<TenantRenewalRecord> recentRecords(String tenantId, int limit) {
        return TenantHelper.ignore(() -> renewalRecordMapper.selectList(
            new LambdaQueryWrapper<TenantRenewalRecord>()
                .eq(TenantRenewalRecord::getTenantId, tenantId)
                .orderByDesc(TenantRenewalRecord::getId)
                .last("limit " + Math.max(1, Math.min(limit, 200)))));
    }
}
