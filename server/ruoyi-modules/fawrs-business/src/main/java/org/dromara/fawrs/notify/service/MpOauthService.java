package org.dromara.fawrs.notify.service;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.redis.utils.RedisUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.notify.domain.TenantNotify;
import org.dromara.fawrs.notify.mapper.TenantNotifyMapper;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 公众号 openid 收集（模板消息触达依赖 openid）
 * snsapi_base 静默授权：批发商后台生成绑定链接 → 接收人在微信内打开 → 回跳 code → 换 openid 回写 tenant_notify
 * mock provider 提供 mock-callback 模拟回跳；apiBase 可覆盖指向本地桩联调
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MpOauthService {

    /** oauth state → tenantId（global: 前缀豁免租户隔离：生成在登录态、回跳是匿名） */
    private static final String STATE_KEY = "global:fawrs:mp:oauth:";

    private final IntegrationProperties properties;
    private final TenantNotifyMapper tenantNotifyMapper;

    /**
     * 生成 openid 绑定链接（批发商后台「微信绑定」入口）
     */
    public String buildBindUrl(String tenantId) {
        if ("mock".equals(properties.getMp().getProvider()) && !properties.isWechatMockAllowed()) {
            throw new ServiceException("演示公众号 OAuth 已禁用，请配置真实公众号凭证", 501);
        }
        String state = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        RedisUtils.setCacheObject(STATE_KEY + state, tenantId, Duration.ofMinutes(10));
        String provider = properties.getMp().getProvider();
        if ("wechat".equals(provider)) {
            IntegrationProperties.Mp.Wechat wechat = properties.getMp().getWechat();
            if (StringUtils.isBlank(wechat.getMpAppId()) || StringUtils.isBlank(wechat.getMpAppSecret())) {
                throw new ServiceException("公众号凭证未配置（fawrs.integration.mp.wechat.mpAppId/mpAppSecret）", 501);
            }
            if (StringUtils.isBlank(wechat.getOauthRedirectUri())) {
                throw new ServiceException("网页授权回跳地址未配置（fawrs.integration.mp.wechat.oauthRedirectUri，指向 /fawrs/mp/oauth/callback 的公网地址）", 501);
            }
            return "https://open.weixin.qq.com/connect/oauth2/authorize?appid=" + wechat.getMpAppId()
                + "&redirect_uri=" + cn.hutool.core.util.URLUtil.encode(wechat.getOauthRedirectUri())
                + "&response_type=code&scope=snsapi_base&state=" + state + "#wechat_redirect";
        }
        if (!"mock".equals(provider)) {
            throw new ServiceException("微信通道已关闭（provider=" + provider + "）", 501);
        }
        String url = "mock://mp/oauth?tenant=" + tenantId + "&state=" + state;
        log.info("[MP-OAUTH] 生成绑定链接（Mock）tenant={} url={}", tenantId, url);
        return url;
    }

    /**
     * 真实回跳：code 换 openid（sns/oauth2/access_token）→ 回写接收人
     */
    public String completeByCode(String state, String code) {
        if (!"wechat".equals(properties.getMp().getProvider())) {
            throw new ServiceException("仅 wechat provider 支持 code 回跳（mock 请用 mock-callback）", 501);
        }
        String tenantId = consumeState(state);
        if (StringUtils.isBlank(code)) {
            throw new ServiceException("授权回跳缺少 code（用户可能取消了授权）");
        }
        IntegrationProperties.Mp.Wechat wechat = properties.getMp().getWechat();
        String resp;
        try {
            resp = cn.hutool.http.HttpUtil.get(apiBase() + "/sns/oauth2/access_token?appid=" + wechat.getMpAppId()
                + "&secret=" + wechat.getMpAppSecret() + "&code=" + code + "&grant_type=authorization_code", 8000);
        } catch (Exception e) {
            throw new ServiceException("微信授权换 openid 请求失败：" + e.getMessage());
        }
        JSONObject json = JSONUtil.parseObj(resp);
        String openid = json.getStr("openid");
        if (StringUtils.isBlank(openid)) {
            throw new ServiceException("微信授权换 openid 失败 errcode=" + json.getInt("errcode") + " " + json.getStr("errmsg"));
        }
        writeOpenid(tenantId, openid);
        log.info("[MP-OAUTH] openid 绑定完成 tenant={} openid={}", tenantId, openid);
        return tenantId;
    }

    /**
     * Mock 回跳：模拟微信侧授权完成（仅 mock provider）
     */
    public String mockCallback(String state) {
        if (!"mock".equals(properties.getMp().getProvider())) {
            throw new ServiceException("仅 mock provider 支持模拟回跳", 501);
        }
        if (!properties.isWechatMockAllowed()) {
            throw new ServiceException("演示公众号 OAuth 已禁用，请使用真实微信授权回跳", 501);
        }
        String tenantId = consumeState(state);
        String openid = "oMOCK_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        writeOpenid(tenantId, openid);
        log.info("[MP-OAUTH] openid 绑定完成（Mock）tenant={} openid={}", tenantId, openid);
        return tenantId;
    }

    /**
     * state 核销（一次性；不存在即过期/伪造）
     */
    private String consumeState(String state) {
        if (StringUtils.isBlank(state)) {
            throw new ServiceException("授权回跳缺少 state");
        }
        String tenantId = RedisUtils.getCacheObject(STATE_KEY + state);
        if (StringUtils.isBlank(tenantId)) {
            throw new ServiceException("授权 state 无效或已过期（请重新生成绑定链接）");
        }
        RedisUtils.deleteObject(STATE_KEY + state);
        return tenantId;
    }

    /**
     * 回写 tenant_notify.notify_openid（保留已配手机号；匿名回跳上下文需豁免租户插件）
     */
    private void writeOpenid(String tenantId, String openid) {
        TenantHelper.ignore(() -> {
            TenantNotify exist = tenantNotifyMapper.selectOne(new LambdaQueryWrapper<TenantNotify>()
                .eq(TenantNotify::getTenantId, tenantId));
            if (exist == null) {
                TenantNotify row = new TenantNotify();
                row.setTenantId(tenantId);
                row.setNotifyOpenid(openid);
                row.setCreateTime(LocalDateTime.now());
                tenantNotifyMapper.insert(row);
            } else {
                exist.setNotifyOpenid(openid);
                exist.setUpdateTime(LocalDateTime.now());
                tenantNotifyMapper.updateById(exist);
            }
        });
    }

    private String apiBase() {
        String base = properties.getMp().getWechat().getApiBase();
        return StringUtils.isBlank(base) ? "https://api.weixin.qq.com" : base;
    }
}
