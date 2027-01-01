package org.dromara.fawrs.identity;

import cn.dev33.satoken.stp.StpUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.model.LoginUser;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.subscription.RenewalModeGuard;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
@RequiredArgsConstructor
public class RenewalModeInterceptor implements HandlerInterceptor {

    private final RenewalModeGuard renewalModeGuard;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!StpUtil.isLogin()) {
            return true;
        }
        LoginUser user = LoginHelper.getLoginUser();
        if (user == null || user instanceof StoreLoginUser) {
            return true;
        }
        renewalModeGuard.checkAdminRequest(user.getTenantId(), request.getMethod(), request.getRequestURI());
        return true;
    }
}
