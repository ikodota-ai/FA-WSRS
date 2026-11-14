package org.dromara.fawrs.integration.sms;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 短信 Mock：只写日志
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "fawrs.integration.sms.provider", havingValue = "mock", matchIfMissing = true)
public class MockSmsService implements SmsService {

    @Override
    public void send(String phone, String templateCode, Map<String, String> params) {
        log.info("[MOCK-SMS] 模拟发送短信 phone={} template={} params={}", phone, templateCode, params);
    }
}
