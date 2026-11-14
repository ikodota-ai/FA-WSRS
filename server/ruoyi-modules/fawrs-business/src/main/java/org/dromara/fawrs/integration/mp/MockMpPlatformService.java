package org.dromara.fawrs.integration.mp;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 微信生态 Mock：授权链接返回 mock://；模板消息只写日志
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "fawrs.integration.mp.provider", havingValue = "mock", matchIfMissing = true)
public class MockMpPlatformService implements MpPlatformService {

    @Override
    public String buildPreAuthUrl(String redirectUri) {
        log.info("[MOCK-MP] 模拟生成预授权链接 redirectUri={}", redirectUri);
        return "mock://wechat/preauth?redirect=" + redirectUri;
    }

    @Override
    public void sendTemplateMessage(String openId, String templateId, Map<String, String> data) {
        log.info("[MOCK-MP] 模拟发送模板消息 openId={} template={} data={}", openId, templateId, data);
    }
}
