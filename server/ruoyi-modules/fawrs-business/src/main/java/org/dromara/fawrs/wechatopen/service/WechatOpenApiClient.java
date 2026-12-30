package org.dromara.fawrs.wechatopen.service;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.redis.utils.RedisUtils;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 微信第三方平台真实 API 客户端（provider=wechat 时生效）
 * component_access_token / pre_auth_code / auth_code 换授权方 token / 刷新授权方 token
 * apiBase 可覆盖（fawrs.integration.mp.wechat.apiBase）：联调/演练指向本地 Mock 微信 API 端点
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WechatOpenApiClient {

    /** component_verify_ticket 缓存 key（微信每 10 分钟推送到授权事件 URL；global: 前缀豁免租户隔离——匿名推送与平台请求共用） */
    public static final String TICKET_KEY = "global:fawrs:wechatopen:component_verify_ticket";
    /** component_access_token 缓存 key（110 分钟，早于 120 分钟官方有效期；global: 前缀豁免租户隔离） */
    public static final String COMPONENT_TOKEN_KEY = "global:fawrs:wechatopen:component_access_token";
    /** 预授权码 → 租户绑定（30 分钟；授权完成回跳携带 auth_code 时定位租户） */
    public static final String PREAUTH_TENANT_KEY = "global:fawrs:wechatopen:preauth_tenant:";

    private final IntegrationProperties properties;

    /**
     * component_access_token（Redis 托管；缺失时用 ticket 实时换取并缓存）
     */
    public String componentToken() {
        String cached = RedisUtils.getCacheObject(COMPONENT_TOKEN_KEY);
        if (StringUtils.isNotBlank(cached)) {
            return cached;
        }
        synchronized (WechatOpenApiClient.class) {
            cached = RedisUtils.getCacheObject(COMPONENT_TOKEN_KEY);
            if (StringUtils.isNotBlank(cached)) {
                return cached;
            }
            return fetchComponentToken();
        }
    }

    /**
     * 主动换取 component_access_token（ticket 缺失报 501；定时复检也走这里）
     */
    public String fetchComponentToken() {
        IntegrationProperties.Mp.Wechat wechat = requireComponentCredentials();
        String ticket = RedisUtils.getCacheObject(TICKET_KEY);
        if (StringUtils.isBlank(ticket)) {
            throw new ServiceException("component_verify_ticket 未就绪（等待微信推送，约 10 分钟一轮；请确认授权事件 URL 已配置且可公网访问）", 501);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("component_appid", wechat.getComponentAppId());
        body.put("component_appsecret", wechat.getComponentAppSecret());
        body.put("component_verify_ticket", ticket);
        JSONObject json = post("/cgi-bin/component/api_component_token", body);
        String token = json.getStr("component_access_token");
        if (StringUtils.isBlank(token)) {
            throw new ServiceException("component_access_token 换取失败 errcode=" + json.getInt("errcode") + " " + json.getStr("errmsg"));
        }
        int expires = json.getInt("expires_in", 7200) - 600;
        RedisUtils.setCacheObject(COMPONENT_TOKEN_KEY, token, Duration.ofSeconds(Math.max(expires, 600)));
        log.info("[WECHAT-OPEN] component_access_token 已更新（{}s 有效）", expires);
        return token;
    }

    /**
     * 预授权码（真实）：api_create_preauthcode
     */
    public String createPreAuthCode() {
        IntegrationProperties.Mp.Wechat wechat = requireComponentCredentials();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("component_appid", wechat.getComponentAppId());
        JSONObject json = post("/cgi-bin/component/api_create_preauthcode?component_access_token=" + componentToken(), body);
        String code = json.getStr("pre_auth_code");
        if (StringUtils.isBlank(code)) {
            throw new ServiceException("pre_auth_code 获取失败 errcode=" + json.getInt("errcode") + " " + json.getStr("errmsg"));
        }
        return code;
    }

    /**
     * 授权回跳 auth_code 换授权方 token（api_query_auth）
     *
     * @return {authorizerAppid, accessToken, refreshToken, expiresIn, funcInfo(JSON 数组字符串)}
     */
    public Map<String, String> queryAuth(String authCode) {
        IntegrationProperties.Mp.Wechat wechat = requireComponentCredentials();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("component_appid", wechat.getComponentAppId());
        body.put("authorization_code", authCode);
        JSONObject json = post("/cgi-bin/component/api_query_auth?component_access_token=" + componentToken(), body);
        JSONObject info = json.getJSONObject("authorization_info");
        if (info == null || StringUtils.isBlank(info.getStr("authorizer_access_token"))) {
            throw new ServiceException("auth_code 换授权方 token 失败 errcode=" + json.getInt("errcode") + " " + json.getStr("errmsg"));
        }
        Map<String, String> result = new LinkedHashMap<>();
        result.put("authorizerAppid", info.getStr("authorizer_appid"));
        result.put("accessToken", info.getStr("authorizer_access_token"));
        result.put("refreshToken", info.getStr("authorizer_refresh_token"));
        result.put("expiresIn", info.getStr("expires_in", "7200"));
        result.put("funcInfo", info.getJSONArray("func_info") == null ? "[]" : info.getJSONArray("func_info").toString());
        return result;
    }

    /**
     * 刷新授权方 token（api_authorizer_token；authorizer_access_token 2 小时有效，refresh_token 长效）
     *
     * @return {accessToken, refreshToken, expiresIn}
     */
    public Map<String, String> refreshAuthorizerToken(String authorizerAppid, String refreshToken) {
        IntegrationProperties.Mp.Wechat wechat = requireComponentCredentials();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("component_appid", wechat.getComponentAppId());
        body.put("authorizer_appid", authorizerAppid);
        body.put("authorizer_refresh_token", refreshToken);
        JSONObject json = post("/cgi-bin/component/api_authorizer_token?component_access_token=" + componentToken(), body);
        String accessToken = json.getStr("authorizer_access_token");
        if (StringUtils.isBlank(accessToken)) {
            throw new ServiceException("授权方 token 刷新失败 errcode=" + json.getInt("errcode") + " " + json.getStr("errmsg"));
        }
        Map<String, String> result = new LinkedHashMap<>();
        result.put("accessToken", accessToken);
        result.put("refreshToken", json.getStr("authorizer_refresh_token"));
        result.put("expiresIn", json.getStr("expires_in", "7200"));
        return result;
    }

    /**
     * 预授权 H5 链接（手机扫码/点击授权；回跳地址携带 tenantId 定位租户）
     */
    public String buildPreAuthUrl(String tenantId, String preAuthCode) {
        IntegrationProperties.Mp.Wechat wechat = requireComponentCredentials();
        if (StringUtils.isBlank(wechat.getAuthRedirectUri())) {
            throw new ServiceException("授权回跳地址未配置（fawrs.integration.mp.wechat.authRedirectUri，指向 /fawrs/wechatopen/landing 的公网地址）", 501);
        }
        RedisUtils.setCacheObject(PREAUTH_TENANT_KEY + preAuthCode, tenantId, Duration.ofMinutes(30));
        String redirect = wechat.getAuthRedirectUri() + (wechat.getAuthRedirectUri().contains("?") ? "&" : "?") + "tenantId=" + tenantId;
        return "https://mp.weixin.qq.com/safe/bindcomponent?action=bindcomponent&no_scan=1"
            + "&component_appid=" + wechat.getComponentAppId()
            + "&pre_auth_code=" + preAuthCode
            + "&redirect_uri=" + cn.hutool.core.util.URLUtil.encode(redirect)
            + "&auth_type=3#wechat_redirect";
    }

    /**
     * 当前授权事件解密器（componentToken/componentAesKey/componentAppId 三件套）
     */
    public WXBizMsgCrypt msgCrypt() {
        IntegrationProperties.Mp.Wechat wechat = requireComponentCredentials();
        if (StringUtils.isBlank(wechat.getComponentToken()) || StringUtils.isBlank(wechat.getComponentAesKey())) {
            throw new ServiceException("第三方平台消息加解密凭证未配置（fawrs.integration.mp.wechat.componentToken/componentAesKey）", 501);
        }
        return new WXBizMsgCrypt(wechat.getComponentToken(), wechat.getComponentAesKey(), wechat.getComponentAppId());
    }

    // ---------- 代码管理（M12 代开发真实链路；授权方 token 由调用方传入） ----------

    /**
     * 上传代码（模板 + ext.json → 授权方小程序草稿；user_version/user_desc 版本标识）
     */
    public void commitCode(String authorizerToken, String templateId, String extJson, String userVersion, String userDesc) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("template_id", templateId);
        body.put("ext_json", extJson);
        body.put("user_version", userVersion);
        body.put("user_desc", userDesc);
        wxaPostWithToken("/wxa/commit", authorizerToken, body);
        log.info("[WECHAT-OPEN-CODE] commit 成功 template={} version={}", templateId, userVersion);
    }

    /**
     * 体验版二维码（PNG 二进制；path 为空取首页）
     */
    public byte[] experienceQrcode(String authorizerToken, String path) {
        String url = apiBase() + "/wxa/get_qrcode?access_token=" + authorizerToken
            + (StringUtils.isBlank(path) ? "" : "&path=" + cn.hutool.core.util.URLUtil.encode(path));
        byte[] resp;
        try {
            resp = cn.hutool.http.HttpRequest.get(url).timeout(8000).execute().bodyBytes();
        } catch (Exception e) {
            throw new ServiceException("微信 API 请求失败 /wxa/get_qrcode：" + e.getMessage());
        }
        // 失败时微信返回 JSON 文本而非图片
        String head = new String(resp, 0, Math.min(resp.length, 1), java.nio.charset.StandardCharsets.UTF_8);
        if ("{".equals(head)) {
            JSONObject err = JSONUtil.parseObj(new String(resp, java.nio.charset.StandardCharsets.UTF_8));
            throw new ServiceException("体验码获取失败 errcode=" + err.getInt("errcode") + " " + err.getStr("errmsg"));
        }
        return resp;
    }

    /**
     * 审核类目列表（submit_audit 组装 item_list 用）
     */
    public JSONObject getCategory(String authorizerToken) {
        return wxaPostWithToken("/wxa/get_category", authorizerToken, Map.of());
    }

    /**
     * 已设置页面列表（submit_audit item_list.address 取值）
     */
    public JSONObject getPage(String authorizerToken) {
        return wxaPostWithToken("/wxa/get_page", authorizerToken, Map.of());
    }

    /**
     * 提交审核（item_list 至少一项：address 页面路径 + title + tag）
     *
     * @return auditid
     */
    public Long submitAudit(String authorizerToken, java.util.List<Map<String, Object>> itemList) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("item_list", itemList);
        JSONObject json = wxaPostWithToken("/wxa/submit_audit", authorizerToken, body);
        Long auditid = json.getLong("auditid");
        log.info("[WECHAT-OPEN-CODE] submit_audit 成功 auditid={}", auditid);
        return auditid;
    }

    /**
     * 查询审核状态（status：0成功 1驳回 2审核中 3队列中 4已撤回；reason 驳回原因）
     */
    public JSONObject getAuditStatus(String authorizerToken, Long auditid) {
        return wxaPostWithToken("/wxa/get_auditstatus", authorizerToken, Map.of("auditid", auditid));
    }

    /**
     * 撤销审核（单个审核单每月限撤 1 次/每天限 1 次——微信限制）
     */
    public void undoCodeAudit(String authorizerToken) {
        wxaPostWithToken("/wxa/undocodeaudit", authorizerToken, Map.of());
        log.info("[WECHAT-OPEN-CODE] undocodeaudit 成功");
    }

    /**
     * 发布（审核通过后）
     */
    public void release(String authorizerToken) {
        wxaPostWithToken("/wxa/release", authorizerToken, Map.of());
        log.info("[WECHAT-OPEN-CODE] release 成功");
    }

    /**
     * 代设置服务器域名（request/socket/upload/download 合法域）
     */
    public void modifyDomain(String authorizerToken, java.util.List<String> requestDomains) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("action", "set");
        body.put("requestdomain", requestDomains);
        body.put("wsrequestdomain", requestDomains);
        body.put("uploaddomain", requestDomains);
        body.put("downloaddomain", requestDomains);
        wxaPostWithToken("/wxa/modify_domain", authorizerToken, body);
        log.info("[WECHAT-OPEN-CODE] modify_domain 成功 domains={}", requestDomains);
    }

    /**
     * 草稿箱列表（平台模板管理；component_access_token）
     */
    public JSONObject getTemplateDraftList() {
        return wxaPostWithToken("/wxa/gettemplatedraftlist", componentToken(), Map.of());
    }

    /**
     * 模板库列表（平台模板管理；component_access_token）
     */
    public JSONObject getTemplateList() {
        return wxaPostWithToken("/wxa/gettemplatelist", componentToken(), Map.of());
    }

    /**
     * 发送小程序订阅消息（授权方 access_token）。
     */
    public JSONObject sendSubscribeMessage(String accessToken, Map<String, Object> body) {
        return wxaPostWithToken("/cgi-bin/message/subscribe/send", accessToken, body);
    }

    private JSONObject wxaPostWithToken(String path, String accessToken, Map<String, Object> body) {
        JSONObject json = post(path + "?access_token=" + accessToken, body);
        Integer errcode = json.getInt("errcode", 0);
        if (errcode != null && errcode != 0) {
            throw new ServiceException("微信代码管理 API 失败 " + path + " errcode=" + errcode + " " + json.getStr("errmsg"));
        }
        return json;
    }

    private IntegrationProperties.Mp.Wechat requireComponentCredentials() {
        IntegrationProperties.Mp.Wechat wechat = properties.getMp().getWechat();
        if (StringUtils.isBlank(wechat.getComponentAppId()) || StringUtils.isBlank(wechat.getComponentAppSecret())) {
            throw new ServiceException("微信第三方平台凭证未配置（fawrs.integration.mp.wechat.componentAppId/componentAppSecret）", 501);
        }
        return wechat;
    }

    private JSONObject post(String path, Map<String, Object> body) {
        String url = apiBase() + path;
        String resp;
        try {
            resp = cn.hutool.http.HttpRequest.post(url).body(JSONUtil.toJsonStr(body)).timeout(8000).execute().body();
        } catch (Exception e) {
            throw new ServiceException("微信 API 请求失败 " + path + "：" + e.getMessage());
        }
        log.debug("[WECHAT-OPEN] POST {} → {}", path, resp);
        return JSONUtil.parseObj(resp);
    }

    private String apiBase() {
        String base = properties.getMp().getWechat().getApiBase();
        return StringUtils.isBlank(base) ? "https://api.weixin.qq.com" : base;
    }
}
