package org.dromara.fawrs.notify.service;

import cn.hutool.http.HttpRequest;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import org.dromara.common.core.exception.ServiceException;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class WecomBotClient {

    public void sendText(String webhook, String content) {
        Map<String, Object> body = Map.of(
            "msgtype", "text",
            "text", Map.of("content", content));
        String response;
        try {
            response = HttpRequest.post(webhook)
                .body(JSONUtil.toJsonStr(body))
                .timeout(8000)
                .execute()
                .body();
        } catch (Exception e) {
            throw new ServiceException("企微群机器人网络请求失败：" + e.getMessage());
        }
        JSONObject json = JSONUtil.parseObj(response);
        Integer errcode = json.getInt("errcode");
        if (errcode == null || errcode != 0) {
            throw new ServiceException("企微群机器人发送失败：" + errcode + " " + json.getStr("errmsg"));
        }
    }
}
