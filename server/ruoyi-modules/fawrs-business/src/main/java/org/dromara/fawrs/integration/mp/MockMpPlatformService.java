package org.dromara.fawrs.integration.mp;

import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 微信生态 Mock：授权链接返回 mock://；模板消息只写日志
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "fawrs.integration.mp.provider", havingValue = "mock", matchIfMissing = true)
public class MockMpPlatformService implements MpPlatformService {

    private final IntegrationProperties properties;

    @Override
    public String buildPreAuthUrl(String redirectUri) {
        assertMockEnabled();
        log.info("[MOCK-MP] 模拟生成预授权链接 redirectUri={}", redirectUri);
        return "mock://wechat/preauth?redirect=" + redirectUri;
    }

    @Override
    public void sendTemplateMessage(String openId, String templateId, Map<String, String> data) {
        assertMockEnabled();
        log.info("[MOCK-MP] 模拟发送模板消息 openId={} template={} data={}", openId, templateId, data);
    }

    private void assertMockEnabled() {
        if (!properties.isWechatMockAllowed()) {
            throw new ServiceException("模拟公众号消息已禁用，请配置真实微信公众号/第三方平台", 501);
        }
    }
}
