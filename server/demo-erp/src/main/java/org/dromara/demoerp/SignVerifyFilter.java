package org.dromara.demoerp;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * /erp/** 签名校验过滤器：X-App-Key / X-Timestamp(秒级,容差300s) / X-Nonce / X-Sign(大写十六进制)
 */
@Component
public class SignVerifyFilter extends OncePerRequestFilter {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final DemoErpState state;

    public SignVerifyFilter(DemoErpState state) {
        this.state = state;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/erp/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        String appKey = request.getHeader("X-App-Key");
        String timestamp = request.getHeader("X-Timestamp");
        String nonce = request.getHeader("X-Nonce");
        String sign = request.getHeader("X-Sign");
        if (appKey == null || timestamp == null || nonce == null || sign == null) {
            reject(response, 40100, "缺少签名请求头（X-App-Key/X-Timestamp/X-Nonce/X-Sign）");
            return;
        }
        String secret = state.secretOf(appKey);
        if (secret == null) {
            reject(response, 40101, "AppKey 不存在：" + appKey);
            return;
        }
        Map<String, String> bizParams = new HashMap<>();
        request.getParameterMap().forEach((key, values) -> bizParams.put(key, values == null || values.length == 0 ? "" : values[0]));
        if (!DemoSignUtil.verify(bizParams, timestamp, nonce, sign, secret)) {
            reject(response, 40102, "签名校验失败（或时间戳超容差 300s）");
            return;
        }
        chain.doFilter(request, response);
    }

    private void reject(HttpServletResponse response, int code, String msg) throws IOException {
        response.setStatus(200);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(OBJECT_MAPPER.writeValueAsString(ErpApiController.fail(code, msg)));
    }
}
