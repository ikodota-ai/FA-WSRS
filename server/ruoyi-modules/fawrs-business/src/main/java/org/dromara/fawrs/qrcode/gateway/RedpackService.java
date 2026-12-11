package org.dromara.fawrs.qrcode.gateway;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 红包发放路由：只有显式 provider=mock 才使用模拟通道。
 * provider=wework 时配置不完整直接拒绝，禁止降级 Mock。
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

    public void assertReady(String tenantId) {
        TenantWeworkConfig config = configService.getByTenant(tenantId);
        if (config != null && TenantWeworkConfig.PROVIDER_WEWORK.equals(config.getProvider())
            && !configService.redpackReady(config)) {
            List<String> missing = configService.missingRedpackFields(config);
            throw new ServiceException("企微红包配置不完整：" + String.join(",", missing));
        }
    }

    public String channel(String tenantId) {
        TenantWeworkConfig config = configService.getByTenant(tenantId);
        return config != null && TenantWeworkConfig.PROVIDER_WEWORK.equals(config.getProvider())
            ? weworkGateway.channel() : mockGateway.channel();
    }

    public RedpackResult send(RedpackCommand command) {
        assertReady(command.tenantId());
        TenantWeworkConfig config = configService.getByTenant(command.tenantId());
        return gatewayFor(config).send(command);
    }

    public RedpackResult query(RedpackCommand command) {
        assertReady(command.tenantId());
        TenantWeworkConfig config = configService.getByTenant(command.tenantId());
        return gatewayFor(config).query(command);
    }

    public SendResult send(String tenantId, String externalUid, int amountFen, String activityName) {
        RedpackResult result = send(new RedpackCommand(tenantId, externalUid, null,
            "LEGACY" + System.nanoTime(), amountFen, activityName));
        if (result.status() != RedpackStatus.SUCCESS) {
            throw new ServiceException(StringUtils.defaultIfBlank(result.failReason(), "红包发放失败"));
        }
        return new SendResult(channel(tenantId), result.channelOrderNo());
    }

    private RedpackGateway gatewayFor(TenantWeworkConfig config) {
        if (config != null && TenantWeworkConfig.PROVIDER_WEWORK.equals(config.getProvider())) {
            return weworkGateway;
        }
        return mockGateway;
    }
}
