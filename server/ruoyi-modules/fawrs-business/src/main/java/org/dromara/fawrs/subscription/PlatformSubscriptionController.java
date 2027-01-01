package org.dromara.fawrs.subscription;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.fawrs.platform.PlatformGuard;
import org.dromara.fawrs.scope.PlatformScopeService;
import org.dromara.system.domain.SysUser;
import org.dromara.common.satoken.utils.LoginHelper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/fawrs/platform/subscription")
@RequiredArgsConstructor
public class PlatformSubscriptionController {

    private final TenantSubscriptionService subscriptionService;
    private final TenantRenewalService renewalService;
    private final PlatformScopeService platformScopeService;

    @SaCheckPermission("fawrs:platform:tenantBilling")
    @GetMapping("/{tenantId}")
    public R<TenantSubscriptionService.SubscriptionView> get(@PathVariable String tenantId) {
        PlatformGuard.requirePlatform();
        platformScopeService.checkTenantVisible(platformScopeService.current(), tenantId);
        return R.ok(subscriptionService.get(tenantId));
    }

    @SaCheckPermission("fawrs:platform:tenantRenew")
    @PutMapping("/{tenantId}/renew")
    public R<TenantRenewalRecordView> renew(@PathVariable String tenantId, @RequestBody RenewCommand command) {
        PlatformGuard.requirePlatform();
        platformScopeService.checkTenantVisible(platformScopeService.current(), tenantId);
        command.setTenantId(tenantId);
        if (command.getOperator() == null) {
            command.setOperator(PlatformGuard.operator());
        }
        return R.ok(TenantRenewalRecordView.from(renewalService.renew(command)));
    }

    @SaCheckPermission("fawrs:platform:tenantRenew")
    @GetMapping("/{tenantId}/records")
    public R<List<TenantRenewalRecordView>> records(@PathVariable String tenantId,
                                                   @RequestParam(defaultValue = "50") int limit) {
        PlatformGuard.requirePlatform();
        platformScopeService.checkTenantVisible(platformScopeService.current(), tenantId);
        return R.ok(renewalService.recentRecords(tenantId, limit).stream()
            .map(TenantRenewalRecordView::from).toList());
    }

    public record TenantRenewalRecordView(
        Long id,
        String tenantId,
        String changeType,
        Long planId,
        String orderNo,
        Integer months,
        java.time.LocalDateTime previousExpireTime,
        java.time.LocalDateTime newExpireTime,
        Integer amountFen,
        String payChannel,
        String operatorName,
        String remark,
        java.time.LocalDateTime createTime
    ) {
        static TenantRenewalRecordView from(org.dromara.fawrs.subscription.domain.TenantRenewalRecord record) {
            return new TenantRenewalRecordView(record.getId(), record.getTenantId(), record.getChangeType(),
                record.getPlanId(), record.getOrderNo(), record.getMonths(), record.getPreviousExpireTime(),
                record.getNewExpireTime(), record.getAmountFen(), record.getPayChannel(),
                record.getOperatorName(), record.getRemark(), record.getCreateTime());
        }
    }
}
