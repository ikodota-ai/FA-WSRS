package org.dromara.fawrs.platform;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.satoken.utils.LoginHelper;

/**
 * 平台域守卫：仅平台租户（000000）可访问总后台
 */
public class PlatformGuard {

    public static final String PLATFORM_TENANT = "000000";

    private PlatformGuard() {
    }

    /**
     * 要求当前登录为平台租户，否则 403
     */
    public static void requirePlatform() {
        if (!PLATFORM_TENANT.equals(LoginHelper.getTenantId())) {
            throw new ServiceException("仅平台运营方可访问", 403);
        }
    }

    /**
     * 当前操作人（审计）
     */
    public static String operator() {
        try {
            return LoginHelper.getLoginUser().getUsername();
        } catch (Exception e) {
            return "platform";
        }
    }
}
