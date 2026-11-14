package org.dromara.demoerp;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * /yonyou/open/api/** 令牌校验过滤器（仅 yonyou profile 装配）：
 * 请求头 access_token 无效或过期 → {code:"40103"}（令牌换取口 /yonyou/open/auth/** 不拦截）
 */
@Profile("yonyou")
@Component
public class YonyouAuthFilter extends OncePerRequestFilter {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final DemoErpState state;

    public YonyouAuthFilter(DemoErpState state) {
        this.state = state;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/yonyou/open/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        if (!state.validYonyouToken(request.getHeader("access_token"))) {
            response.setStatus(200);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write(OBJECT_MAPPER.writeValueAsString(
                YonyouApiController.fail("40103", "access_token 无效或已过期")));
            return;
        }
        chain.doFilter(request, response);
    }
}
