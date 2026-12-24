package org.dromara.fawrs.wechatopen.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.redis.utils.RedisUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.wechatopen.domain.WechatOpenAuthorizer;
import org.dromara.fawrs.wechatopen.mapper.WechatOpenAuthorizerMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 微信第三方平台授权托管：预授权码/授权回写入库（AES）/解绑/component_token 托管
 * 开发期 mock provider 全流程可跑；真实凭证（componentAppId/Secret/Token/AesKey）到位后切换 wechat provider
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WechatOpenService {

    // global: 前缀豁免租户 Redis 隔离（微信匿名推送写入 vs 平台管理员请求读取，跨上下文共用）
    private static final String COMPONENT_TICKET_KEY = WechatOpenApiClient.TICKET_KEY;
    private static final String COMPONENT_TOKEN_KEY = WechatOpenApiClient.COMPONENT_TOKEN_KEY;

    private final WechatOpenAuthorizerMapper authorizerMapper;
    private final WechatOpenCrypto crypto;
    private final IntegrationProperties properties;
    private final WechatOpenApiClient apiClient;

    /**
     * 预授权链接（平台生成 → 发给租户扫码授权）
     */
    public String preAuthUrl(String tenantId) {
        String provider = properties.getMp().getProvider();
        if ("wechat".equals(provider)) {
            String preAuthCode = apiClient.createPreAuthCode();
            String url = apiClient.buildPreAuthUrl(tenantId, preAuthCode);
            log.info("[WECHAT-OPEN] 生成预授权链接（真实）tenant={}", tenantId);
            return url;
        }
        if (!"mock".equals(provider)) {
            throw new ServiceException("微信第三方平台通道已关闭（provider=" + provider + "）", 501);
        }
        assertMockAllowed("第三方平台模拟授权");
        String preAuthCode = "MOCK-PRE-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        RedisUtils.setCacheObject(COMPONENT_TICKET_KEY + ":preauth:" + preAuthCode, tenantId, Duration.ofMinutes(30));
        String url = "mock://wechatopen/preauth?tenant=" + tenantId + "&pre_auth_code=" + preAuthCode;
        log.info("[WECHAT-OPEN] 生成预授权链接（Mock）tenant={} url={}", tenantId, url);
        return url;
    }

    /**
     * Mock 授权：模拟租户扫码 + 微信回调（auth_code 换 authorizer token）全流程
     */
    public Map<String, Object> mockAuthorize(String tenantId, String preAuthCode) {
        if (!"mock".equals(properties.getMp().getProvider())) {
            throw new ServiceException("仅 mock provider 支持模拟授权", 501);
        }
        assertMockAllowed("第三方平台模拟授权");
        String cacheKey = COMPONENT_TICKET_KEY + ":preauth:" + preAuthCode;
        String cachedTenant = RedisUtils.getCacheObject(cacheKey);
        if (cachedTenant == null || !cachedTenant.equals(tenantId)) {
            throw new ServiceException("预授权码无效或已过期（mock 授权需先申请预授权链接）");
        }
        RedisUtils.deleteObject(cacheKey);
        // 模拟微信侧返回的授权方信息
        String appid = "wxMOCK" + tenantId + UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String accessToken = "MOCK-ACC-" + UUID.randomUUID().toString().replace("-", "");
        String refreshToken = "MOCK-REF-" + UUID.randomUUID().toString().replace("-", "");
        upsertAuthorizer(tenantId, appid, accessToken, refreshToken, "[\"小程序开发管理\",\"代码管理\"]");
        // 授权成功后即可托管 component_token（Mock）
        RedisUtils.setCacheObject(COMPONENT_TOKEN_KEY, "MOCK-COMPONENT-TOKEN-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8),
            Duration.ofMinutes(110));
        log.info("[WECHAT-OPEN] Mock 授权完成 tenant={} appid={}", tenantId, appid);
        return authorizerView(tenantId);
    }

    /**
     * 真实微信授权事件/授权回调接收（component_verify_ticket + 授权通知；开发期接收明文 JSON）
     */
    public String receiveComponentMessage(Map<String, String> body) {
        String infoType = body.get("InfoType");
        if ("component_verify_ticket".equals(infoType)) {
            String ticket = body.get("ComponentVerifyTicket");
            if (StringUtils.isBlank(ticket)) {
                throw new ServiceException("ComponentVerifyTicket 缺失");
            }
            RedisUtils.setCacheObject(COMPONENT_TICKET_KEY, ticket, Duration.ofHours(12));
            log.info("[WECHAT-OPEN] component_verify_ticket 已托管");
            return "success";
        }
        if ("authorized".equals(infoType) || "updateauthorized".equals(infoType)) {
            log.info("[WECHAT-OPEN] 收到授权通知 infoType={} appid={}（真实流程用 auth_code 换 token；当前由 mockAuthorize 覆盖）",
                infoType, body.get("AuthorizerAppid"));
            return "success";
        }
        if ("unauthorized".equals(infoType)) {
            String appid = body.get("AuthorizerAppid");
            TenantHelper.ignore(() -> {
                WechatOpenAuthorizer row = authorizerMapper.selectOne(new LambdaQueryWrapper<WechatOpenAuthorizer>()
                    .eq(WechatOpenAuthorizer::getAuthorizerAppid, appid));
                if (row != null) {
                    row.setStatus("1");
                    row.setUpdateTime(LocalDateTime.now());
                    authorizerMapper.updateById(row);
                }
            });
            log.info("[WECHAT-OPEN] 授权已取消 appid={}", appid);
            return "success";
        }
        log.warn("[WECHAT-OPEN] 未识别事件 infoType={}", infoType);
        return "success";
    }

    /**
     * component_access_token（Redis 托管；真实流程由 ticket 定时换取）
     */
    public String componentToken() {
        if ("wechat".equals(properties.getMp().getProvider())) {
            return apiClient.componentToken();
        }
        String token = RedisUtils.getCacheObject(COMPONENT_TOKEN_KEY);
        if (StringUtils.isBlank(token)) {
            throw new ServiceException("component_access_token 未就绪（等待微信推送 ticket 或先完成一次 mock 授权）", 501);
        }
        return token;
    }

    /**
     * 授权回跳绑定（真实流程）：auth_code 换授权方 token 入库（AES）
     */
    public Map<String, Object> bindByAuthCode(String tenantId, String authCode) {
        if (!"wechat".equals(properties.getMp().getProvider())) {
            throw new ServiceException("仅 wechat provider 支持 auth_code 绑定（mock 请用模拟授权）", 501);
        }
        if (StringUtils.isBlank(tenantId) || StringUtils.isBlank(authCode)) {
            throw new ServiceException("tenantId/authCode 不能为空");
        }
        Map<String, String> auth = apiClient.queryAuth(authCode);
        upsertAuthorizer(tenantId, auth.get("authorizerAppid"), auth.get("accessToken"), auth.get("refreshToken"), auth.get("funcInfo"));
        log.info("[WECHAT-OPEN] auth_code 绑定完成 tenant={} appid={}", tenantId, auth.get("authorizerAppid"));
        return authorizerView(tenantId);
    }

    /**
     * component_access_token 定时复检（10 分钟；缺失时实时换取）
     */
    @Scheduled(fixedDelay = 600_000, initialDelay = 600_000)
    public void refreshComponentToken() {
        if (!"wechat".equals(properties.getMp().getProvider())) {
            return;
        }
        try {
            String cached = RedisUtils.getCacheObject(WechatOpenApiClient.COMPONENT_TOKEN_KEY);
            if (StringUtils.isBlank(cached)) {
                apiClient.fetchComponentToken();
            }
        } catch (Exception e) {
            log.warn("[WECHAT-OPEN] component_token 定时复检失败：{}", e.getMessage());
        }
    }

    /**
     * 授权方 token 定时刷新（30 分钟；授权满 90 分钟的行刷新一次，authorizer_access_token 2 小时有效）
     */
    @Scheduled(fixedDelay = 1_800_000, initialDelay = 1_800_000)
    public void refreshAuthorizerTokens() {
        if (!"wechat".equals(properties.getMp().getProvider())) {
            return;
        }
        TenantHelper.ignore(() -> {
            java.util.List<WechatOpenAuthorizer> rows = authorizerMapper.selectList(new LambdaQueryWrapper<WechatOpenAuthorizer>()
                .eq(WechatOpenAuthorizer::getStatus, "0"));
            for (WechatOpenAuthorizer row : rows) {
                if (row.getAuthTime() != null && row.getAuthTime().isAfter(LocalDateTime.now().minusMinutes(90))) {
                    continue;
                }
                try {
                    Map<String, String> refreshed = apiClient.refreshAuthorizerToken(row.getAuthorizerAppid(), crypto.decrypt(row.getRefreshToken()));
                    row.setAccessToken(crypto.encrypt(refreshed.get("accessToken")));
                    if (StringUtils.isNotBlank(refreshed.get("refreshToken"))) {
                        row.setRefreshToken(crypto.encrypt(refreshed.get("refreshToken")));
                    }
                    row.setAuthTime(LocalDateTime.now());
                    row.setUpdateTime(LocalDateTime.now());
                    authorizerMapper.updateById(row);
                    log.info("[WECHAT-OPEN] 授权方 token 已刷新 appid={}", row.getAuthorizerAppid());
                } catch (Exception e) {
                    log.warn("[WECHAT-OPEN] 授权方 token 刷新失败 appid={}：{}", row.getAuthorizerAppid(), e.getMessage());
                }
            }
        });
    }

    /**
     * 授权方详情（token 脱敏返回）
     */
    public Map<String, Object> authorizerView(String tenantId) {
        return TenantHelper.ignore(() -> {
            WechatOpenAuthorizer row = authorizerMapper.selectOne(new LambdaQueryWrapper<WechatOpenAuthorizer>()
                .eq(WechatOpenAuthorizer::getTenantId, tenantId));
            Map<String, Object> view = new LinkedHashMap<>();
            if (row == null || !"0".equals(row.getStatus())) {
                view.put("authorized", false);
                return view;
            }
            view.put("authorized", true);
            view.put("authorizerAppid", row.getAuthorizerAppid());
            view.put("accessTokenMasked", crypto.mask(row.getAccessToken()));
            view.put("refreshTokenMasked", crypto.mask(row.getRefreshToken()));
            view.put("funcInfo", row.getFuncInfo());
            view.put("authTime", row.getAuthTime());
            return view;
        });
    }

    /**
     * 解除授权（平台手动）
     */
    public void unbind(String tenantId) {
        TenantHelper.ignore(() -> {
            WechatOpenAuthorizer row = authorizerMapper.selectOne(new LambdaQueryWrapper<WechatOpenAuthorizer>()
                .eq(WechatOpenAuthorizer::getTenantId, tenantId));
            if (row == null || !"0".equals(row.getStatus())) {
                throw new ServiceException("租户未授权，无需解绑");
            }
            row.setStatus("1");
            row.setUpdateTime(LocalDateTime.now());
            authorizerMapper.updateById(row);
            log.info("[WECHAT-OPEN] 平台解绑 tenant={}", tenantId);
        });
    }

    /**
     * 授权方是否已授权（发布前置校验用）
     */
    public WechatOpenAuthorizer requireAuthorized(String tenantId) {
        return TenantHelper.ignore(() -> {
            WechatOpenAuthorizer row = authorizerMapper.selectOne(new LambdaQueryWrapper<WechatOpenAuthorizer>()
                .eq(WechatOpenAuthorizer::getTenantId, tenantId));
            if (row == null || !"0".equals(row.getStatus())) {
                throw new ServiceException("租户小程序未授权，请先完成第三方平台授权（预授权链接扫码）");
            }
            return row;
        });
    }

    /**
     * 按授权方 appid 查授权行（审核事件按 appid 定位租户）
     */
    public WechatOpenAuthorizer findByAppid(String authorizerAppid) {
        if (StringUtils.isBlank(authorizerAppid)) {
            return null;
        }
        return authorizerMapper.selectOne(new LambdaQueryWrapper<WechatOpenAuthorizer>()
            .eq(WechatOpenAuthorizer::getAuthorizerAppid, authorizerAppid));
    }

    /**
     * 授权方 access_token 明文（代发代码管理 API 用；AES 解密自授权行）
     */
    public String authorizerAccessToken(String tenantId) {
        WechatOpenAuthorizer row = requireAuthorized(tenantId);
        return crypto.decrypt(row.getAccessToken());
    }

    /**
     * 当前通道模式（mock/wechat/disabled）
     */
    public String provider() {
        return properties.getMp().getProvider();
    }

    private void assertMockAllowed(String feature) {
        if (!properties.isWechatMockAllowed()) {
            throw new ServiceException(feature + "演示通道已禁用，请配置真实微信第三方平台凭证", 501);
        }
    }

    private void upsertAuthorizer(String tenantId, String appid, String accessToken, String refreshToken, String funcInfo) {
        TenantHelper.ignore(() -> {
            WechatOpenAuthorizer row = authorizerMapper.selectOne(new LambdaQueryWrapper<WechatOpenAuthorizer>()
                .eq(WechatOpenAuthorizer::getTenantId, tenantId));
            if (row == null) {
                row = new WechatOpenAuthorizer();
                row.setTenantId(tenantId);
                row.setCreateTime(LocalDateTime.now());
            }
            row.setAuthorizerAppid(appid);
            row.setAccessToken(crypto.encrypt(accessToken));
            row.setRefreshToken(crypto.encrypt(refreshToken));
            row.setFuncInfo(funcInfo);
            row.setStatus("0");
            row.setAuthTime(LocalDateTime.now());
            row.setUpdateTime(LocalDateTime.now());
            if (row.getId() == null) {
                authorizerMapper.insert(row);
            } else {
                authorizerMapper.updateById(row);
            }
        });
    }
}
