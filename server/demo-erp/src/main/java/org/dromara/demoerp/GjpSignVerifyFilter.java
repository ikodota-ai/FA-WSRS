package org.dromara.demoerp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * /gjp/** 签名校验过滤器（仅 gjp profile 装配）：
 * 请求头 appkey / timestamp(秒级,容差300s) / nonce / sign(大写 MD5 十六进制)；
 * 签名范围 = JSON body 全部标量字段（数组/对象不参与）+ timestamp + nonce
 */
@Profile("gjp")
@Component
public class GjpSignVerifyFilter extends OncePerRequestFilter {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final DemoErpState state;

    public GjpSignVerifyFilter(DemoErpState state) {
        this.state = state;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/gjp/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        String appKey = request.getHeader("appkey");
        String timestamp = request.getHeader("timestamp");
        String nonce = request.getHeader("nonce");
        String sign = request.getHeader("sign");
        if (appKey == null || timestamp == null || nonce == null || sign == null) {
            reject(response, "GJP-401", "缺少签名请求头（appkey/timestamp/nonce/sign）");
            return;
        }
        String secret = state.secretOf(appKey);
        if (secret == null) {
            reject(response, "GJP-401", "appkey 不存在：" + appKey);
            return;
        }
        CachedBodyRequestWrapper wrapped = new CachedBodyRequestWrapper(request);
        Map<String, String> scalarParams = new HashMap<>();
        try {
            JsonNode body = OBJECT_MAPPER.readTree(wrapped.getBody());
            body.fields().forEachRemaining(entry -> {
                if (entry.getValue().isValueNode()) {
                    scalarParams.put(entry.getKey(), entry.getValue().asText());
                }
            });
        } catch (Exception e) {
            reject(response, "GJP-400", "请求体非合法 JSON");
            return;
        }
        if (!GjpDemoSignUtil.verify(scalarParams, timestamp, nonce, sign, secret)) {
            reject(response, "GJP-401", "签名校验失败（或时间戳超容差 300s）");
            return;
        }
        chain.doFilter(wrapped, response);
    }

    private void reject(HttpServletResponse response, String errorCode, String errorDesc) throws IOException {
        response.setStatus(200);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(OBJECT_MAPPER.writeValueAsString(GjpApiController.fail(errorCode, errorDesc)));
    }

    /**
     * 请求体可重复读包装（验签先读一次，控制器再读一次）
     */
    static class CachedBodyRequestWrapper extends HttpServletRequestWrapper {

        private final byte[] body;

        CachedBodyRequestWrapper(HttpServletRequest request) throws IOException {
            super(request);
            this.body = request.getInputStream().readAllBytes();
        }

        byte[] getBody() {
            return body;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream in = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public boolean isFinished() {
                    return in.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener readListener) {
                }

                @Override
                public int read() {
                    return in.read();
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }
    }
}
