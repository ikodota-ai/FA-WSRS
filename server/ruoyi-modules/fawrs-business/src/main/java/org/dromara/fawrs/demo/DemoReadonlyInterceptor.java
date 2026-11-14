package org.dromara.fawrs.demo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.satoken.utils.LoginHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;

/**
 * 演示只读拦截（M13 readonly 模式）：演示租户登录后的写请求（非 GET/HEAD/OPTIONS）一律拒绝；
 * 豁免登录/登出/验证码等 auth 端点；未登录请求不拦（本无写权限，由各自鉴权把关）
 */
@Component
@RequiredArgsConstructor
public class DemoReadonlyInterceptor implements HandlerInterceptor {

    static final String READONLY_MESSAGE = "演示环境为只读模式，数据不可修改（如需体验完整操作，请联系运营切换「每日重置」模式）";
    static final String READONLY_USER_MESSAGE = "演示账号为只读：数据仅供查看，修改操作已被禁用";

    private final DemoModeService demoModeService;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String method = request.getMethod();
        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method) || "OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }
        String uri = request.getRequestURI();
        if (uri.contains("/auth/") || uri.contains("/captcha") || uri.contains("/logout")) {
            return true;
        }
        String username = currentUsername();
        String message = null;
        if (demoModeService.isReadonlyUser(username)) {
            message = READONLY_USER_MESSAGE;
        } else if (demoModeService.isReadonlyActive(currentTenantId())) {
            message = READONLY_MESSAGE;
        }
        if (message == null) {
            return true;
        }
        response.setStatus(200);
        response.setContentType("application/json;charset=UTF-8");
        response.getOutputStream().write(("{\"code\":403,\"msg\":\"" + message + "\",\"data\":null}")
            .getBytes(StandardCharsets.UTF_8));
        return false;
    }

    private String currentUsername() {
        try {
            String username = LoginHelper.getUsername();
            return StringUtils.isBlank(username) ? null : username;
        } catch (Exception e) {
            return null;
        }
    }

    private String currentTenantId() {
        try {
            String tenantId = LoginHelper.getTenantId();
            return StringUtils.isBlank(tenantId) ? null : tenantId;
        } catch (Exception e) {
            return null;
        }
    }
}
