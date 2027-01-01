package org.dromara.fawrs.identity;

import cn.hutool.json.JSONUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.domain.model.LoginUser;
import org.dromara.common.core.utils.ServletUtils;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.subscription.RenewalModeGuard;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 门店端接口守卫：/store-api/** 仅允许 商家/门店/店员 token 访问
 */
@Component
@RequiredArgsConstructor
public class StoreAuthInterceptor implements HandlerInterceptor {

    private final RenewalModeGuard renewalModeGuard;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        LoginUser user = LoginHelper.getLoginUser();
        if (user instanceof StoreLoginUser) {
            try {
                renewalModeGuard.assertStoreAccess(user.getTenantId());
                return true;
            } catch (ServiceException ex) {
                int code = ex.getCode() == null ? 403 : ex.getCode();
                ServletUtils.renderString(response, JSONUtil.toJsonStr(R.fail(code, ex.getMessage())));
                return false;
            }
        }
        ServletUtils.renderString(response, JSONUtil.toJsonStr(R.fail(403, "请使用门店端账号访问")));
        return false;
    }
}
