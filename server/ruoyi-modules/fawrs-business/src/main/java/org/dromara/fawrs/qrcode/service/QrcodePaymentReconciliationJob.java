package org.dromara.fawrs.qrcode.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class QrcodePaymentReconciliationJob {

    private final QrcodePaymentOrderMapper orderMapper;
    private final QrcodeClaimOrderService orderService;
    private final QrcodePaymentService paymentService;

    @Value("${fawrs.qrcode.payment-query-enabled:true}")
    private boolean queryEnabled;

    @Scheduled(fixedDelay = 60_000L, initialDelay = 60_000L)
    public void scheduledRun() {
        if (queryEnabled) {
            runOnce();
        }
    }

    public void runOnce() {
        LocalDateTime now = LocalDateTime.now();
        List<QrcodePaymentOrder> candidates = TenantHelper.ignore(() -> orderMapper.selectList(
            new LambdaQueryWrapper<QrcodePaymentOrder>()
                .in(QrcodePaymentOrder::getStatus, QrcodePaymentOrder.STATUS_PROCESSING,
                    QrcodePaymentOrder.STATUS_UNKNOWN)
                .and(wrapper -> wrapper.isNull(QrcodePaymentOrder::getNextQueryTime)
                    .or().le(QrcodePaymentOrder::getNextQueryTime, now))
                .orderByAsc(QrcodePaymentOrder::getNextQueryTime)
                .orderByAsc(QrcodePaymentOrder::getId)
                .last("limit 100")));
        for (QrcodePaymentOrder candidate : candidates) {
            try {
                if (!orderService.claimDueQuery(candidate)) {
                    continue;
                }
                TenantHelper.dynamic(candidate.getTenantId(),
                    () -> paymentService.syncClaimedOrder(candidate.getId()));
            } catch (Exception e) {
                log.warn("[活码对账] 单笔支付单同步失败 orderId={}", candidate.getId(), e);
            }
        }
    }
}
