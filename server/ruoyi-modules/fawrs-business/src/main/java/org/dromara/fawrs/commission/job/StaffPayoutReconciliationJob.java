package org.dromara.fawrs.commission.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.commission.domain.StaffPayoutOrder;
import org.dromara.fawrs.commission.mapper.StaffPayoutOrderMapper;
import org.dromara.fawrs.commission.service.StaffWxPayoutService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class StaffPayoutReconciliationJob {

    private final StaffPayoutOrderMapper orderMapper;
    private final StaffWxPayoutService wxPayoutService;

    @Value("${fawrs.commission.payout-query-enabled:true}")
    private boolean queryEnabled;

    @Scheduled(fixedDelay = 60_000L, initialDelay = 120_000L)
    public void scheduledRun() {
        if (queryEnabled) {
            runOnce();
        }
    }

    public void runOnce() {
        LocalDateTime now = LocalDateTime.now();
        List<StaffPayoutOrder> candidates = TenantHelper.ignore(() -> orderMapper.selectList(
            new LambdaQueryWrapper<StaffPayoutOrder>()
                .in(StaffPayoutOrder::getStatus, StaffPayoutOrder.STATUS_PROCESSING,
                    StaffPayoutOrder.STATUS_UNKNOWN)
                .and(wrapper -> wrapper.isNull(StaffPayoutOrder::getNextQueryTime)
                    .or().le(StaffPayoutOrder::getNextQueryTime, now))
                .orderByAsc(StaffPayoutOrder::getNextQueryTime)
                .orderByAsc(StaffPayoutOrder::getId)
                .last("limit 100")));
        for (StaffPayoutOrder candidate : candidates) {
            try {
                TenantHelper.ignore(() -> {
                    wxPayoutService.sync(candidate.getTenantId(), candidate.getId(), now);
                    return null;
                });
            } catch (Exception e) {
                log.warn("[店员佣金对账] 单笔付款单同步失败 orderId={}", candidate.getId(), e);
            }
        }
    }
}
