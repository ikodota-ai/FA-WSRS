package org.dromara.fawrs.integration.mp;

import java.util.Map;

/**
 * 微信生态（公众号模板消息 + 第三方平台小程序代发）
 */
public interface MpPlatformService {

    /**
     * 第三方平台预授权链接（租户小程序扫码授权代发）
     */
    String buildPreAuthUrl(String redirectUri);

    /**
     * 发送公众号模板消息
     */
    void sendTemplateMessage(String openId, String templateId, Map<String, String> data);
}
