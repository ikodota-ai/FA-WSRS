package org.dromara.fawrs.subscription;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.constant.SystemConstants;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.platform.PlatformGuard;
import org.dromara.system.domain.SysConfig;
import org.dromara.system.domain.SysTenant;
import org.dromara.system.mapper.SysConfigMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Date;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class RenewalModeGuard {

    public static final String KEY_GRACE_DAYS = "fawrs.subscription.renew-grace-days";

    private static final Set<String> GET_ALLOWED_PATHS = Set.of(
        "/system/user/getInfo",
        "/system/menu/getRouters",
        "/fawrs/subscription/current",
        "/fawrs/subscription/plans",
        "/fawrs/subscription/pay-config",
        "/fawrs/subscription/records",
        "/fawrs/workbench/notice",
        "/fawrs/demo/info",
        "/fawrs/platform/impersonation/current"
    );

    private final TenantSubscriptionService subscriptionService;
    private final SysConfigMapper configMapper;

    public int graceDays() {
        String value = TenantHelper.ignore(() -> {
            SysConfig config = configMapper.selectOne(new LambdaQueryWrapper<SysConfig>()
                .eq(SysConfig::getTenantId, PlatformGuard.PLATFORM_TENANT)
                .eq(SysConfig::getConfigKey, KEY_GRACE_DAYS)
                .last("limit 1"));
            return config == null ? "" : config.getConfigValue();
        });
        if (StringUtils.isBlank(value)) {
            return 7;
        }
        try {
            return Math.max(0, Math.min(365, Integer.parseInt(value.trim())));
        } catch (NumberFormatException ex) {
            return 7;
        }
    }

    public boolean allowsExpiredAdminLogin(Date expireTime) {
        return expireTime != null && withinGrace(expireTime);
    }

    public boolean isRenewalOnly(Long userId, String tenantId) {
        if (StringUtils.isBlank(tenantId) || PlatformGuard.PLATFORM_TENANT.equals(tenantId)) {
            return false;
        }
        SysTenant tenant = requireTenant(tenantId);
        return SystemConstants.NORMAL.equals(tenant.getStatus())
            && tenant.getExpireTime() != null
            && new Date().after(tenant.getExpireTime())
            && withinGrace(tenant.getExpireTime());
    }

    public void checkAdminRequest(String tenantId, String method, String path) {
        if (StringUtils.isBlank(tenantId) || PlatformGuard.PLATFORM_TENANT.equals(tenantId)) {
            return;
        }
        SysTenant tenant = requireTenant(tenantId);
        if (SystemConstants.DISABLE.equals(tenant.getStatus())) {
            throw new ServiceException("企业已停用，请联系平台", 403);
        }
        if (tenant.getExpireTime() == null || !new Date().after(tenant.getExpireTime())) {
            return;
        }
        if (withinGrace(tenant.getExpireTime())) {
            if (isAllowedRequest(method, path)) {
                return;
            }
            throw new ServiceException("企业服务已到期，当前仅可访问服务订阅与续费功能", 403);
        }
        throw new ServiceException("企业服务已超过续费宽限期，请联系平台续费", 403);
    }

    public void assertStoreAccess(String tenantId) {
        if (StringUtils.isBlank(tenantId) || PlatformGuard.PLATFORM_TENANT.equals(tenantId)) {
            throw new ServiceException("企业信息无效", 403);
        }
        SysTenant tenant = requireTenant(tenantId);
        if (SystemConstants.DISABLE.equals(tenant.getStatus())) {
            throw new ServiceException("企业已停用，门店端暂时无法使用", 403);
        }
        if (tenant.getExpireTime() != null && new Date().after(tenant.getExpireTime())) {
            throw new ServiceException("企业服务已到期，门店端已停止使用，请联系平台续费", 403);
        }
    }

    public static boolean isAllowedRequest(String method, String path) {
        if ("OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }
        String normalized = normalize(path);
        if ("/auth/logout".equals(normalized)) {
            return true;
        }
        if ("GET".equalsIgnoreCase(method) && GET_ALLOWED_PATHS.contains(normalized)) {
            return true;
        }
        if ("/fawrs/subscription/orders".equals(normalized)) {
            return "POST".equalsIgnoreCase(method);
        }
        if ("/fawrs/pay/mock-notify".equals(normalized)) {
            return "POST".equalsIgnoreCase(method);
        }
        if ("GET".equalsIgnoreCase(method) && normalized.startsWith("/fawrs/subscription/orders/")) {
            String orderNo = normalized.substring("/fawrs/subscription/orders/".length());
            return StringUtils.isNotBlank(orderNo) && !orderNo.contains("/");
        }
        return "/fawrs/platform/impersonation/exit".equals(normalized)
            && "POST".equalsIgnoreCase(method);
    }

    private boolean withinGrace(Date expireTime) {
        LocalDateTime expiry = TenantSubscriptionService.toLocalDateTime(expireTime);
        return SubscriptionTermPolicy.inGrace(expiry, LocalDateTime.now(), graceDays());
    }

    private SysTenant requireTenant(String tenantId) {
        return TenantHelper.ignore(() -> subscriptionService.requireTenant(tenantId));
    }

    private static String normalize(String path) {
        if (path == null) {
            return "";
        }
        int query = path.indexOf('?');
        String value = query >= 0 ? path.substring(0, query) : path;
        if (value.startsWith("/prod-api/")) {
            value = value.substring("/prod-api".length());
        }
        if (value.length() > 1 && value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }
}
