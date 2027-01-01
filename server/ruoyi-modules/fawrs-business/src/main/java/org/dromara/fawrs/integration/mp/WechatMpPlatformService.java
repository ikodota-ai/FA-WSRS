package org.dromara.fawrs.integration.mp;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.redis.utils.RedisUtils;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 微信生态真实通道（公众号模板消息；第三方平台代发待 M5.2）
 * 凭证（mpAppId/mpAppSecret）留空时所有操作报 501（开发期用 mock provider）
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "fawrs.integration.mp.provider", havingValue = "wechat")
public class WechatMpPlatformService implements MpPlatformService {

    // global: 前缀豁免租户 Redis 隔离（公众号 access_token 为平台级，欠费提醒等租户上下文触发的发送也共用）
    private static final String TOKEN_CACHE_KEY = "global:fawrs:wechat:mp_access_token";

    private final IntegrationProperties properties;

    @Override
    public String buildPreAuthUrl(String redirectUri) {
        throw new ServiceException("微信第三方平台代发未启用（M5.2；当前请用 mock provider）", 501);
    }

    @Override
    public void sendTemplateMessage(String openId, String templateId, Map<String, String> data) {
        IntegrationProperties.Mp.Wechat wechat = properties.getMp().getWechat();
        if (StringUtils.isBlank(wechat.getMpAppId()) || StringUtils.isBlank(wechat.getMpAppSecret())) {
            throw new ServiceException("公众号凭证未配置：请在服务器 .env 设置 FAWRS_INTEGRATION_MP_PROVIDER=wechat、FAWRS_INTEGRATION_MP_WECHAT_MP_APP_ID 和 FAWRS_INTEGRATION_MP_WECHAT_MP_APP_SECRET，然后重启后端", 501);
        }
        if (StringUtils.isBlank(templateId)) {
            throw new ServiceException("公众号模板ID未配置（fawrs_platform_config 的 notify.mp.tplid.{scene}）", 501);
        }
        String accessToken = accessToken(wechat);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("touser", openId);
        body.put("template_id", templateId);
        Map<String, Object> dataMap = new LinkedHashMap<>();
        data.forEach((key, value) -> dataMap.put(key, Map.of("value", value == null ? "" : value)));
        body.put("data", dataMap);
        String resp = cn.hutool.http.HttpRequest
            .post(apiBase() + "/cgi-bin/message/template/send?access_token=" + accessToken)
            .body(JSONUtil.toJsonStr(body))
            .timeout(8000)
            .execute().body();
        JSONObject json = JSONUtil.parseObj(resp);
        if (json.getInt("errcode", -1) != 0) {
            // token 失效：清缓存下次重建
            if (json.getInt("errcode") == 40001 || json.getInt("errcode") == 42001) {
                RedisUtils.deleteObject(TOKEN_CACHE_KEY);
            }
            throw new ServiceException("公众号模板消息发送失败 errcode=" + json.getInt("errcode") + " " + json.getStr("errmsg"));
        }
        log.info("[WECHAT-MP] 模板消息已发送 openId={} template={} msgid={}", openId, templateId, json.getLong("msgid"));
    }

    /**
     * 通道存活检查（channel-check）：client_credential 取 access_token 验证公众号凭证有效
     */
    public String checkLiveness() {
        IntegrationProperties.Mp.Wechat wechat = properties.getMp().getWechat();
        if (StringUtils.isBlank(wechat.getMpAppId()) || StringUtils.isBlank(wechat.getMpAppSecret())) {
            throw new ServiceException("公众号凭证未配置：请在服务器 .env 配置 FAWRS_INTEGRATION_MP_WECHAT_MP_APP_ID/MP_APP_SECRET 并重启后端", 501);
        }
        accessToken(wechat);
        return "公众号 access_token 获取成功（mpAppId=" + wechat.getMpAppId() + "）";
    }

    /**
     * 公众号 access_token（Redis 缓存，提前 5 分钟过期）
     */
    private String accessToken(IntegrationProperties.Mp.Wechat wechat) {
        String cached = RedisUtils.getCacheObject(TOKEN_CACHE_KEY);
        if (StringUtils.isNotBlank(cached)) {
            return cached;
        }
        synchronized (WechatMpPlatformService.class) {
            cached = RedisUtils.getCacheObject(TOKEN_CACHE_KEY);
            if (StringUtils.isNotBlank(cached)) {
                return cached;
            }
            String resp = cn.hutool.http.HttpUtil.get(apiBase() + "/cgi-bin/token?grant_type=client_credential"
                + "&appid=" + wechat.getMpAppId() + "&secret=" + wechat.getMpAppSecret(), 8000);
            JSONObject json = JSONUtil.parseObj(resp);
            String token = json.getStr("access_token");
            if (StringUtils.isBlank(token)) {
                throw new ServiceException("公众号 access_token 获取失败：" + resp);
            }
            int expires = json.getInt("expires_in", 7200) - 300;
            RedisUtils.setCacheObject(TOKEN_CACHE_KEY, token, Duration.ofSeconds(Math.max(expires, 300)));
            return token;
        }
    }

    private String apiBase() {
        String base = properties.getMp().getWechat().getApiBase();
        return StringUtils.isBlank(base) ? "https://api.weixin.qq.com" : base;
    }
}
