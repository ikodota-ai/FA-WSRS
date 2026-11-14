package org.dromara.fawrs.qrcode.gateway;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.springframework.stereotype.Service;

/**
 * 红包发放路由：按租户级凭证选择通道（PRD §18.9 留空=Mock 降级）
 * provider=wework 且四要素齐全 → 企微红包（契约先行，未接入前降级 Mock 并告警）；其余 → Mock
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RedpackService {

    /** 发放结果（通道 + 单号） */
    public record SendResult(String channel, String orderNo) {
    }

    private final TenantWeworkConfigService configService;
    private final MockRedpackGateway mockGateway;
    private final WeworkRedpackGateway weworkGateway;

    public SendResult send(String tenantId, String externalUid, int amountFen, String activityName) {
        TenantWeworkConfig config = configService.getByTenant(tenantId);
        if (configService.ready(config)) {
            try {
                return new SendResult(weworkGateway.channel(),
                    weworkGateway.sendRedpack(tenantId, externalUid, amountFen, activityName));
            } catch (Exception e) {
                log.warn("[活码领奖] 企微通道未就绪降级 Mock tenant={} err={}", tenantId, e.getMessage());
            }
        }
        return new SendResult(mockGateway.channel(),
            mockGateway.sendRedpack(tenantId, externalUid, amountFen, activityName));
    }
}
