package org.dromara.fawrs.qrcode.service;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.redis.utils.RedisUtils;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * 企业微信真实 API 客户端（WECHAT-COM-MAPPING.md §3/§4）
 * access_token Redis 缓存（7000s，早于 7200s 官方有效期；42001 强制重取一次）；
 * apiBase 可覆盖（fawrs.integration.qrcode.wework-api-base）：联调/演练指向本地桩
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WeworkApiClient {

    /** access_token 缓存 key 前缀（按租户隔离；global: 前缀豁免租户 Redis 前缀） */
    public static final String TOKEN_KEY_PREFIX = "global:fawrs:wework:access_token:";
    public static final String UNSUPPORTED_EXTERNAL_USERID_MESSAGE =
        "该企微外部联系人暂不支持领取，请使用微信用户身份扫码";

    private final TenantWeworkConfigService configService;
    private final IntegrationProperties properties;

    /**
     * access_token（缓存优先；forceRefresh 强制重取）
     */
    public String accessToken(TenantWeworkConfig config, boolean forceRefresh) {
        String key = TOKEN_KEY_PREFIX + config.getTenantId();
        if (!forceRefresh) {
            String cached = RedisUtils.getCacheObject(key);
            if (StringUtils.isNotBlank(cached)) {
                return cached;
            }
        }
        String url = apiBase() + "/cgi-bin/gettoken?corpid=" + config.getCorpId()
            + "&corpsecret=" + configService.corpSecretOf(config);
        JSONObject json = get(url);
        String token = json.getStr("access_token");
        if (StringUtils.isBlank(token)) {
            throw new ServiceException("企微 access_token 获取失败 errcode=" + json.getInt("errcode")
                + " " + json.getStr("errmsg"));
        }
        RedisUtils.setCacheObject(key, token, Duration.ofSeconds(7000));
        return token;
    }

    /**
     * OAuth code 换用户身份（snsapi_privateinfo 回跳）
     *
     * @return {externalUserid 或 userid；外部联系人给 externalUserid}
     */
    public Map<String, String> getUserInfo(TenantWeworkConfig config, String code) {
        JSONObject json = getWithToken(config, "/cgi-bin/auth/getuserinfo?code=" + code);
        Map<String, String> result = new LinkedHashMap<>();
        result.put("externalUserid", json.getStr("external_userid"));
        result.put("userid", json.getStr("userid"));
        result.put("userTicket", json.getStr("user_ticket"));
        return result;
    }

    /**
     * 发送新客户欢迎语（文本；welcome_code 一次性，20 分钟内有效）
     */
    public void sendWelcomeText(TenantWeworkConfig config, String welcomeCode, String content) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("welcome_code", welcomeCode);
        body.put("text", Map.of("content", content));
        postWithToken(config, "/cgi-bin/externalcontact/send_welcome_msg", body);
        log.info("[企微] 欢迎语已发送 tenant={} welcomeCode={}", config.getTenantId(), welcomeCode);
    }

    /**
     * 自建应用文本消息（风险预警等企业内部通知）。
     */
    public void sendApplicationText(TenantWeworkConfig config, String userid, String content) {
        if (StringUtils.isBlank(config.getAgentId())) {
            throw new ServiceException("企微应用 agentid 未配置");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("touser", userid);
        body.put("msgtype", "text");
        body.put("agentid", config.getAgentId());
        body.put("text", Map.of("content", content));
        body.put("safe", 0);
        postWithToken(config, "/cgi-bin/message/send", body);
    }

    public JSONObject addContactWay(TenantWeworkConfig config, String state, List<String> userIds) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", 2);
        body.put("scene", 2);
        body.put("is_temp", true);
        body.put("state", state);
        body.put("user", userIds);
        body.put("remark", "溯源码领奖");
        body.put("skip_verify", true);
        return postWithToken(config, "/cgi-bin/externalcontact/add_contact_way", body);
    }

    public JSONObject addFixedContactWay(TenantWeworkConfig config, String userid) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", 2);
        body.put("scene", 2);
        body.put("is_temp", false);
        body.put("user", List.of(userid));
        body.put("remark", "员工领奖联系码");
        body.put("skip_verify", true);
        return postWithToken(config, "/cgi-bin/externalcontact/add_contact_way", body);
    }

    public List<String> listFollowUsers(TenantWeworkConfig config) {
        JSONObject json = getWithToken(config, "/cgi-bin/externalcontact/get_follow_user_list");
        JSONArray followUsers = json.getJSONArray("follow_user");
        Set<String> userIds = new LinkedHashSet<>();
        if (followUsers != null) {
            for (int index = 0; index < followUsers.size(); index++) {
                String userid = followUsers.getStr(index);
                if (StringUtils.isNotBlank(userid)) {
                    userIds.add(userid.trim());
                }
            }
        }
        return List.copyOf(userIds);
    }

    public WeworkUserDetail getUserDetail(TenantWeworkConfig config, String userid) {
        if (StringUtils.isBlank(userid)) {
            throw new ServiceException("企微成员 userid 不能为空");
        }
        String path = "/cgi-bin/user/get?userid="
            + URLEncoder.encode(userid, StandardCharsets.UTF_8);
        JSONObject json = getWithToken(config, path);
        return new WeworkUserDetail(userid, json.getStr("name"), json.getStr("avatar"));
    }

    public WeworkExternalContact getExternalContact(TenantWeworkConfig config, String externalUserid) {
        if (StringUtils.isBlank(externalUserid)) {
            throw new ServiceException("企微外部联系人不能为空");
        }
        String path = "/cgi-bin/externalcontact/get?external_userid="
            + URLEncoder.encode(externalUserid, StandardCharsets.UTF_8);
        JSONObject json = getWithToken(config, path);
        JSONObject externalContact = json.getJSONObject("external_contact");
        String unionid = externalContact == null ? null : externalContact.getStr("unionid");
        Set<String> followUserIds = new LinkedHashSet<>();
        JSONArray followUsers = json.getJSONArray("follow_user");
        if (followUsers != null) {
            for (int index = 0; index < followUsers.size(); index++) {
                JSONObject followUser = followUsers.getJSONObject(index);
                String userid = followUser == null ? null : followUser.getStr("userid");
                if (StringUtils.isNotBlank(userid)) {
                    followUserIds.add(userid);
                }
            }
        }
        return new WeworkExternalContact(externalUserid, unionid, followUserIds);
    }

    /**
     * 企微外部联系人转微信 openid，用于企业红包收款。
     * wo 开头的外部联系人官方明确不支持转换。
     */
    public String convertToOpenid(TenantWeworkConfig config, String externalUserid) {
        if (StringUtils.isBlank(externalUserid)) {
            throw new ServiceException("企微外部联系人不能为空");
        }
        if (externalUserid.startsWith("wo")) {
            throw new ServiceException(UNSUPPORTED_EXTERNAL_USERID_MESSAGE);
        }
        JSONObject json = postWithToken(config, "/cgi-bin/externalcontact/convert_to_openid",
            Map.of("external_userid", externalUserid));
        String openid = json.getStr("openid");
        if (StringUtils.isBlank(openid)) {
            throw new ServiceException("企微外部联系人转换 openid 失败");
        }
        return openid;
    }

    // ---------- 内部 ----------

    private JSONObject getWithToken(TenantWeworkConfig config, String path) {
        JSONObject json = get(apiBase() + path + (path.contains("?") ? "&" : "?")
            + "access_token=" + accessToken(config, false));
        if (json.getInt("errcode", 0) == 42001 || json.getInt("errcode", 0) == 40014) {
            // token 失效：强制重取一次重试
            json = get(apiBase() + path + (path.contains("?") ? "&" : "?")
                + "access_token=" + accessToken(config, true));
        }
        assertSuccess(json, path);
        return json;
    }

    private JSONObject postWithToken(TenantWeworkConfig config, String path, Map<String, Object> body) {
        JSONObject json = post(apiBase() + path + "?access_token=" + accessToken(config, false), body);
        if (json.getInt("errcode", 0) == 42001 || json.getInt("errcode", 0) == 40014) {
            json = post(apiBase() + path + "?access_token=" + accessToken(config, true), body);
        }
        assertSuccess(json, path);
        return json;
    }

    private void assertSuccess(JSONObject json, String path) {
        Integer errcode = json.getInt("errcode", 0);
        if (errcode != null && errcode != 0) {
            throw new ServiceException("企微 API 调用失败 " + path + " errcode=" + errcode + " " + json.getStr("errmsg"));
        }
    }

    private JSONObject get(String url) {
        String resp;
        try {
            resp = cn.hutool.http.HttpRequest.get(url).timeout(8000).execute().body();
        } catch (Exception e) {
            throw new ServiceException("企微 API 请求失败：" + e.getMessage());
        }
        log.debug("[企微] GET {} → {}", url, resp);
        return JSONUtil.parseObj(resp);
    }

    private JSONObject post(String url, Map<String, Object> body) {
        String resp;
        try {
            resp = cn.hutool.http.HttpRequest.post(url).body(JSONUtil.toJsonStr(body)).timeout(8000).execute().body();
        } catch (Exception e) {
            throw new ServiceException("企微 API 请求失败：" + e.getMessage());
        }
        log.debug("[企微] POST {} → {}", url, resp);
        return JSONUtil.parseObj(resp);
    }

    private String apiBase() {
        String base = properties.getQrcode().getWeworkApiBase();
        return StringUtils.isBlank(base) ? "https://qyapi.weixin.qq.com" : base;
    }

    public record WeworkUserDetail(String userid, String name, String avatar) {
    }
}
