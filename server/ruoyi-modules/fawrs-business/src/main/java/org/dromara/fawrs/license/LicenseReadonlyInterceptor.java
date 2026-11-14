package org.dromara.fawrs.license;

import cn.hutool.json.JSONUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.utils.ServletUtils;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 许可只读拦截器：授权过期/超限/无效时拦截一切写请求（读不受影响，登录/验证码放行）
 */
@Component
@RequiredArgsConstructor
public class LicenseReadonlyInterceptor implements HandlerInterceptor {

    /** 永远放行的写路径前缀（登录/登出/验证码/门店端登录） */
    private static final String[] WRITE_WHITELIST = {"/auth", "/store-api/auth"};

    private final LicenseService licenseService;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!licenseService.isReadonly()) {
            return true;
        }
        String method = request.getMethod();
        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method) || "OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }
        String uri = request.getRequestURI();
        for (String prefix : WRITE_WHITELIST) {
            if (uri.startsWith(prefix)) {
                return true;
            }
        }
        ServletUtils.renderString(response, JSONUtil.toJsonStr(
            R.fail(403, "系统授权已过期或超出许可范围，请联系软件供应商（许可状态: " + licenseService.getStatus() + "）")));
        return false;
    }
}
