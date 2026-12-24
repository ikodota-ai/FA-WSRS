package org.dromara.fawrs.qrcode.gateway;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimLog;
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
    private final List<RedpackGateway> gateways;
    private final IntegrationProperties properties;

    public void assertReady(String tenantId) {
        TenantWeworkConfig config = configService.getByTenant(tenantId);
        assertReady(config, channel(config));
    }

    private void assertReady(RedpackCommand command, TenantWeworkConfig config) {
        String channel = StringUtils.blankToDefault(command.channel(), channel(config));
        assertReady(config, channel);
    }

    private void assertReady(TenantWeworkConfig config, String channel) {
        if (QrcodeClaimLog.CHANNEL_MOCK.equals(channel) && !properties.isWechatMockAllowed()) {
            throw new ServiceException("现金红包/转账演示通道已禁用，请配置真实企业微信或微信支付凭证", 501);
        }
        if (QrcodeClaimLog.CHANNEL_WEWORK_REDPACK.equals(channel)
            && !configService.redpackReady(config)) {
            List<String> missing = configService.missingRedpackFields(config);
            throw new ServiceException("企微红包配置不完整：" + String.join(",", missing));
        }
        if (QrcodeClaimLog.CHANNEL_WX_TRANSFER.equals(channel)
            && !configService.redpackReady(config)) {
            List<String> missing = configService.missingRedpackFields(config);
            throw new ServiceException("新版商家转账配置不完整：" + String.join(",", missing));
        }
    }

    public String channel(String tenantId) {
        return channel(configService.getByTenant(tenantId));
    }

    public RedpackResult send(RedpackCommand command) {
        TenantWeworkConfig config = configService.getByTenant(command.tenantId());
        assertReady(command, config);
        return gatewayFor(command, config).send(command);
    }

    public RedpackResult query(RedpackCommand command) {
        TenantWeworkConfig config = configService.getByTenant(command.tenantId());
        assertReady(command, config);
        return gatewayFor(command, config).query(command);
    }

    public SendResult send(String tenantId, String externalUid, int amountFen, String activityName) {
        RedpackResult result = send(new RedpackCommand(tenantId, externalUid, null,
            "LEGACY" + System.nanoTime(), amountFen, activityName));
        if (result.status() != RedpackStatus.SUCCESS) {
            throw new ServiceException(StringUtils.defaultIfBlank(result.failReason(), "红包发放失败"));
        }
        return new SendResult(channel(tenantId), result.channelOrderNo());
    }

    private String channel(TenantWeworkConfig config) {
        if (config != null && TenantWeworkConfig.PROVIDER_WEWORK.equals(config.getProvider())) {
            return QrcodeClaimLog.CHANNEL_WEWORK_REDPACK;
        }
        if (config != null && TenantWeworkConfig.PROVIDER_WX_TRANSFER.equals(config.getProvider())) {
            return QrcodeClaimLog.CHANNEL_WX_TRANSFER;
        }
        return QrcodeClaimLog.CHANNEL_MOCK;
    }

    private RedpackGateway gatewayFor(RedpackCommand command, TenantWeworkConfig config) {
        String requestedChannel = StringUtils.blankToDefault(command.channel(), channel(config));
        return gateways.stream()
            .filter(gateway -> gateway.channel().equals(requestedChannel))
            .findFirst()
            .orElseThrow(() -> new ServiceException("支付通道未实现或未启用：" + requestedChannel));
    }
}
