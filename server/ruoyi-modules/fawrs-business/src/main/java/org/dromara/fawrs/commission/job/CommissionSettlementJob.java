package org.dromara.fawrs.commission.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.commission.service.CommissionSettlementService;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Slf4j
@Component
@EnableScheduling
@RequiredArgsConstructor
public class CommissionSettlementJob {

    private final CommissionSettlementService settlementService;

    @Scheduled(fixedDelay = 60_000L, initialDelay = 90_000L)
    public void refresh() {
        for (String tenantId : settlementService.activeTenantIds()) {
            try {
                TenantHelper.ignore(() -> {
                    settlementService.refreshTenant(tenantId, LocalDateTime.now());
                    return null;
                });
            } catch (Exception e) {
                log.warn("[佣金账期] 租户 {} 刷新失败：{}", tenantId, e.getMessage());
            }
        }
    }
}
