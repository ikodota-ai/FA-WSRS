package org.dromara.fawrs.notify.service;

import lombok.RequiredArgsConstructor;
import org.dromara.fawrs.wechatopen.service.WechatOpenApiClient;
import org.dromara.fawrs.wechatopen.service.WechatOpenService;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class MpSubscribeClient {

    private final WechatOpenService wechatOpenService;
    private final WechatOpenApiClient apiClient;

    public void send(String tenantId, String openid, String templateId, String page,
                     Map<String, String> data) {
        Map<String, Object> wxData = new LinkedHashMap<>();
        data.forEach((key, value) -> wxData.put(key, Map.of("value", value == null ? "" : value)));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("touser", openid);
        body.put("template_id", templateId);
        if (page != null && !page.isBlank()) {
            body.put("page", page);
        }
        body.put("data", wxData);
        String accessToken = wechatOpenService.authorizerAccessToken(tenantId);
        apiClient.sendSubscribeMessage(accessToken, body);
    }
}
