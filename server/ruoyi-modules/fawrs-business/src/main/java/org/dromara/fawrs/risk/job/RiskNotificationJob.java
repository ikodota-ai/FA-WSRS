package org.dromara.fawrs.risk.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.fawrs.risk.service.RiskNotificationService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class RiskNotificationJob {

    private final RiskNotificationService notificationService;

    @Scheduled(fixedDelay = 60_000L, initialDelay = 90_000L)
    public void runOnce() {
        try {
            notificationService.dispatchPending();
            notificationService.escalateSms();
        } catch (Exception e) {
            log.warn("[风险通知] 定时任务异常：{}", e.getMessage());
        }
    }
}
