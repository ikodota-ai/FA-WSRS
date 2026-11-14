package org.dromara.fawrs.integration.sms;

import java.util.Map;

/**
 * 短信发送
 */
public interface SmsService {

    /**
     * 发送模板短信
     *
     * @param phone        手机号
     * @param templateCode 模板编码
     * @param params       模板变量
     */
    void send(String phone, String templateCode, Map<String, String> params);
}
