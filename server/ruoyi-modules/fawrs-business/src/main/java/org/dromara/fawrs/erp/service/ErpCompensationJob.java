package org.dromara.fawrs.erp.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.erp.domain.ErpSyncLog;
import org.dromara.fawrs.erp.mapper.ErpSyncLogMapper;
import org.dromara.fawrs.sales.service.ErpPushService;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.LocalDateTime;
import java.util.List;

/**
 * ERP 推送定时补偿（PRD 4.5：异步任务推送，失败可补偿）
 * 每 60s 扫描 7 天内 retry_count<5 且 70s 未更新的 pending/error 日志重推；租户 ERP 停用时 ErpPushService 自动跳过
 */
@Slf4j
@Configuration
@EnableScheduling
@RequiredArgsConstructor
public class ErpCompensationJob {

    private static final int MAX_RETRY = 5;

    private final ErpSyncLogMapper erpSyncLogMapper;
    private final ErpPushService erpPushService;

    @Scheduled(fixedDelay = 60_000L, initialDelay = 60_000L)
    public void compensate() {
        List<ErpSyncLog> logs = TenantHelper.ignore(() ->
            erpSyncLogMapper.selectList(new LambdaQueryWrapper<ErpSyncLog>()
                .in(ErpSyncLog::getStatus, "pending", "error")
                .lt(ErpSyncLog::getRetryCount, MAX_RETRY)
                .lt(ErpSyncLog::getUpdateTime, LocalDateTime.now().minusSeconds(70))
                .gt(ErpSyncLog::getCreateTime, LocalDateTime.now().minusDays(7))
                .orderByAsc(ErpSyncLog::getId)
                .last("limit 50")));
        if (logs == null || logs.isEmpty()) {
            return;
        }
        log.info("[ERP-补偿] 本轮扫描到 {} 条待重推", logs.size());
        for (ErpSyncLog syncLog : logs) {
            erpPushService.rePush(syncLog.getId());
        }
    }
}
