package org.dromara.fawrs.qrcode.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.tenant.helper.TenantHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class QrcodeLocationRetentionJob {

    private final QrcodeLocationService locationService;

    @Scheduled(cron = "0 20 3 * * ?")
    public void purgeExpired() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(QrcodeLocationService.RETENTION_DAYS);
        try {
            int deleted = TenantHelper.ignore(() -> locationService.purgeExpired(cutoff));
            if (deleted > 0) {
                log.info("[顾客定位] 清理 {} 天前记录 {} 条", QrcodeLocationService.RETENTION_DAYS, deleted);
            }
        } catch (Exception e) {
            log.warn("[顾客定位] 历史记录清理失败: {}", e.getMessage());
        }
    }
}
