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
 * /kingdee/api/** 会话校验过滤器（仅 kingdee profile 装配）：
 * 请求头 kdservice-sessionid 无效或过期 → IsSuccess=false ErrorCode=40100（登录口 /kingdee/api/auth/** 不拦截）
 */
@Profile("kingdee")
@Component
public class KingdeeSessionFilter extends OncePerRequestFilter {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final DemoErpState state;

    public KingdeeSessionFilter(DemoErpState state) {
        this.state = state;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/kingdee/api/")
            || request.getRequestURI().startsWith("/kingdee/api/auth/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        if (!state.validKingdeeSession(request.getHeader("kdservice-sessionid"))) {
            response.setStatus(200);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write(OBJECT_MAPPER.writeValueAsString(
                KingdeeApiController.fail("40100", "会话无效或已过期")));
            return;
        }
        chain.doFilter(request, response);
    }
}
