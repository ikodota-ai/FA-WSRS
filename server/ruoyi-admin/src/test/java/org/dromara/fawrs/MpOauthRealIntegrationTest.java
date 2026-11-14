package org.dromara.fawrs;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.notify.domain.TenantNotify;
import org.dromara.fawrs.notify.mapper.TenantNotifyMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * M7 公众号 openid 收集（wechat 通道）集成测试
 * api-base 指向本地桩：真实绑定链接（open.weixin.qq.com 授权地址）→ callback?code 换 openid → 回写 tenant_notify
 */
@SpringBootTest(properties = {
    "fawrs.integration.mp.provider=wechat",
    "fawrs.integration.mp.wechat.mp-app-id=wxMPSTUBAPPID",
    "fawrs.integration.mp.wechat.mp-app-secret=stub-mp-secret",
    "fawrs.integration.mp.wechat.oauth-redirect-uri=http://127.0.0.1/fawrs/mp/oauth/callback",
    "fawrs.integration.mp.wechat.api-base=${stub.wx.api:http://127.0.0.1:1}"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class MpOauthRealIntegrationTest {

    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String TENANT_A = "100001";

    private static final HttpServer STUB = startStub();

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private TenantNotifyMapper tenantNotifyMapper;

    @Test
    @DisplayName("真实通道：snsapi_base 链接 → callback code 换 openid 回写 → 厂商报错原文透传")
    void realOauthBindFlow() throws Exception {
        // 1. 批发商生成真实绑定链接（跳微信授权页，snsapi_base 静默授权）
        String csaToken = login(TENANT_A, "csa", "123456");
        JsonNode oauth = call(csaToken, "GET", "/fawrs/notify/oauth-url", null);
        assertEquals(200, oauth.get("code").asInt(), "生成绑定链接失败：" + oauth);
        String url = oauth.at("/data/url").asText();
        assertTrue(url.startsWith("https://open.weixin.qq.com/connect/oauth2/authorize?appid=wxMPSTUBAPPID"), "微信授权链接：" + url);
        assertTrue(url.contains("scope=snsapi_base"), "应为静默授权：" + url);
        String state = url.substring(url.indexOf("&state=") + 7, url.indexOf("#wechat_redirect"));

        // 2. 微信回跳 callback?code=good → 桩返回 openid → 回写
        MvcResult ok = mockMvc.perform(get("/fawrs/mp/oauth/callback").param("code", "good").param("state", state))
            .andExpect(status().isOk()).andReturn();
        assertTrue(ok.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("绑定成功"),
            "回跳应成功：" + ok.getResponse().getContentAsString(StandardCharsets.UTF_8));
        TenantNotify row = TenantHelper.ignore(() -> tenantNotifyMapper.selectOne(new LambdaQueryWrapper<TenantNotify>()
            .eq(TenantNotify::getTenantId, TENANT_A)));
        assertEquals("oREAL_STUB_OPENID", row.getNotifyOpenid());

        // 3. 厂商报错（code=bad → errcode 40029）→ 失败页透传厂商错误
        JsonNode oauth2 = call(csaToken, "GET", "/fawrs/notify/oauth-url", null);
        String state2 = oauth2.at("/data/url").asText();
        state2 = state2.substring(state2.indexOf("&state=") + 7, state2.indexOf("#wechat_redirect"));
        MvcResult bad = mockMvc.perform(get("/fawrs/mp/oauth/callback").param("code", "bad").param("state", state2))
            .andExpect(status().isOk()).andReturn();
        String badBody = bad.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(badBody.contains("绑定失败") && badBody.contains("40029"), "应透传厂商错误：" + badBody);

        // 4. mock 回跳在 wechat 模式下拒绝（501 页面）
        MvcResult mockDenied = mockMvc.perform(get("/fawrs/mp/oauth/mock-callback").param("state", "x"))
            .andExpect(status().isOk()).andReturn();
        assertTrue(mockDenied.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("仅 mock provider"),
            "wechat 模式禁用 mock 回跳");
    }

    private String login(String tenantId, String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                .header("clientid", ADMIN_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"tenantId\":\"" + tenantId + "\",\"username\":\"" + username + "\",\"password\":\""
                    + password + "\",\"clientId\":\"" + ADMIN_CLIENT_ID + "\",\"grantType\":\"password\"}")
                    .getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = readJson(result);
        assertEquals(200, root.get("code").asInt(), "登录失败(" + tenantId + "/" + username + ")：" + root);
        return root.at("/data/access_token").asText();
    }

    private JsonNode call(String token, String method, String url, String body) throws Exception {
        var request = "POST".equals(method) ? post(url) : get(url);
        request.headers(auth(token));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body.getBytes(StandardCharsets.UTF_8));
        }
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        return readJson(result);
    }

    private HttpHeaders auth(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("clientid", ADMIN_CLIENT_ID);
        headers.add("Authorization", "Bearer " + token);
        return headers;
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /**
     * 本地微信 API 桩：sns/oauth2/access_token（code=good 返回 openid，其余返回 errcode 40029）
     */
    private static HttpServer startStub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/sns/oauth2/access_token", exchange -> {
                String query = exchange.getRequestURI().getQuery() == null ? "" : exchange.getRequestURI().getQuery();
                String json = query.contains("code=good")
                    ? "{\"access_token\":\"STUB-WEB-TOKEN\",\"expires_in\":7200,\"openid\":\"oREAL_STUB_OPENID\",\"scope\":\"snsapi_base\"}"
                    : "{\"errcode\":40029,\"errmsg\":\"invalid code\"}";
                respond(exchange, json);
            });
            server.start();
            System.setProperty("stub.wx.api", "http://127.0.0.1:" + server.getAddress().getPort());
            return server;
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
