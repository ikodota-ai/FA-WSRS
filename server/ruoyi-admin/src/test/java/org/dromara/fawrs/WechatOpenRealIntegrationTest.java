package org.dromara.fawrs;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.dromara.common.redis.utils.RedisUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.wechatopen.domain.WechatOpenAuthorizer;
import org.dromara.fawrs.wechatopen.mapper.WechatOpenAuthorizerMapper;
import org.dromara.fawrs.wechatopen.service.WXBizMsgCrypt;
import org.dromara.fawrs.wechatopen.service.WechatOpenApiClient;
import org.dromara.fawrs.wechatopen.service.WechatOpenCrypto;
import org.dromara.fawrs.wechatopen.service.WechatOpenService;
import org.junit.jupiter.api.AfterAll;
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
import org.springframework.test.web.servlet.ResultActions;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * M7 微信第三方平台真实通道（provider=wechat）集成测试
 * 本地 JDK HttpServer 桩住微信 API 端点（api-base 指向桩），覆盖：加密 ticket 推送/验签拒绝/
 * 真实预授权链接/授权回跳 auth_code 绑定（AES 入库）/授权方 token 定时刷新/mock 入口 501/unauthorized 解绑
 */
@SpringBootTest(properties = {
    "fawrs.integration.mp.provider=wechat",
    "fawrs.integration.mp.wechat.component-app-id=" + WechatOpenRealIntegrationTest.APP_ID,
    "fawrs.integration.mp.wechat.component-app-secret=stub-secret",
    "fawrs.integration.mp.wechat.component-token=" + WechatOpenRealIntegrationTest.MSG_TOKEN,
    "fawrs.integration.mp.wechat.component-aes-key=" + WechatOpenRealIntegrationTest.AES_KEY,
    "fawrs.integration.mp.wechat.auth-redirect-uri=http://127.0.0.1/fawrs/wechatopen/landing",
    "fawrs.integration.mp.wechat.api-base=${stub.wx.api:http://127.0.0.1:1}"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class WechatOpenRealIntegrationTest {

    static final String APP_ID = "wxb11529c136998cb6";
    static final String MSG_TOKEN = "pamtest";
    static final String AES_KEY = "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFE";

    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String PLATFORM = "000000";
    private static final String TENANT_A = "100001";

    private static final HttpServer STUB = startStub();

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private WechatOpenAuthorizerMapper authorizerMapper;
    @Autowired
    private WechatOpenCrypto crypto;
    @Autowired
    private WechatOpenService wechatOpenService;

    @AfterAll
    static void cleanupRedis() {
        RedisUtils.deleteObject(WechatOpenApiClient.TICKET_KEY);
        RedisUtils.deleteObject(WechatOpenApiClient.COMPONENT_TOKEN_KEY);
    }

    @Test
    @DisplayName("真实通道全链路：加密 ticket→验签拒绝→预授权→auth_code 绑定→token 刷新→mock 入口 501→unauthorized 解绑")
    void realChannelFullFlow() throws Exception {
        // 1. 加密推送 component_verify_ticket → Redis 托管
        String ticket = "ticket@@@STUB-TICKET-1";
        String ticketXml = "<xml><AppId><![CDATA[" + APP_ID + "]]></AppId>"
            + "<CreateTime>1409304348</CreateTime>"
            + "<InfoType><![CDATA[component_verify_ticket]]></InfoType>"
            + "<ComponentVerifyTicket><![CDATA[" + ticket + "]]></ComponentVerifyTicket></xml>";
        postEncrypted(ticketXml, "1409304348", "xxxxxx").andExpect(status().isOk()).andExpect(content().string("success"));
        assertEquals(ticket, RedisUtils.getCacheObject(WechatOpenApiClient.TICKET_KEY));

        // 2. 签名不符 → 拒绝（报签名校验失败）
        MvcResult bad = postEncrypted(ticketXml, "1409304348", "xxxxxx", "12345").andReturn();
        assertTrue(bad.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("加密消息签名校验失败"),
            "应拒绝错误签名：" + bad.getResponse().getContentAsString(StandardCharsets.UTF_8));

        // 3. 平台预授权（真实链路：component_token 换取 → pre_auth_code → H5 链接）
        String platformToken = login(PLATFORM, "admin", "admin123");
        JsonNode pre = call(platformToken, "POST", "/fawrs/platform/wechatopen/preauth/" + TENANT_A, null);
        assertEquals(200, pre.get("code").asInt(), "预授权失败：" + pre);
        assertEquals("STUB-PREAUTH-123", pre.at("/data/preAuthCode").asText());
        assertTrue(pre.at("/data/url").asText().contains("mp.weixin.qq.com/safe/bindcomponent"), "H5 授权链接：" + pre);
        assertTrue(pre.at("/data/url").asText().contains("tenantId=" + TENANT_A), "回跳应带 tenantId：" + pre);

        // 4. 授权回跳 landing → auth_code 换授权方 token 绑定（AES 入库）
        MvcResult landing = mockMvc.perform(get("/fawrs/wechatopen/landing")
                .param("auth_code", "STUB-AUTH-1").param("tenantId", TENANT_A))
            .andExpect(status().isOk()).andReturn();
        assertTrue(landing.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("授权成功"));
        WechatOpenAuthorizer row = authorizerRow(TENANT_A);
        assertNotNull(row, "授权方应入库");
        assertEquals("wxSTUBAPP123", row.getAuthorizerAppid());
        assertEquals("STUB-ACC-TOKEN", crypto.decrypt(row.getAccessToken()));
        assertEquals("STUB-REF-TOKEN", crypto.decrypt(row.getRefreshToken()));
        assertEquals("0", row.getStatus());

        // 5. 授权方 token 到期刷新（stub 返回新 token 对）
        TenantHelper.ignore(() -> {
            WechatOpenAuthorizer stale = authorizerRow(TENANT_A);
            stale.setAuthTime(LocalDateTime.now().minusHours(3));
            authorizerMapper.updateById(stale);
        });
        wechatOpenService.refreshAuthorizerTokens();
        row = authorizerRow(TENANT_A);
        assertEquals("STUB-ACC-TOKEN-2", crypto.decrypt(row.getAccessToken()));
        assertEquals("STUB-REF-TOKEN-2", crypto.decrypt(row.getRefreshToken()));

        // 6. wechat 模式下 mock 入口拒绝（501）
        JsonNode mockDenied = call(platformToken, "POST", "/fawrs/platform/wechatopen/mock-authorize/" + TENANT_A, "{\"preAuthCode\":\"x\"}");
        assertEquals(501, mockDenied.get("code").asInt(), "wechat 模式应禁用 mock 授权：" + mockDenied);

        // 7. mode 接口回报 wechat（前端据此隐藏 mock 入口）
        JsonNode mode = call(platformToken, "GET", "/fawrs/platform/wechatopen/mode", null);
        assertEquals("wechat", mode.at("/data/provider").asText());

        // 8. 加密 unauthorized 事件 → 解绑
        String unauthXml = "<xml><AppId><![CDATA[" + APP_ID + "]]></AppId><CreateTime>1409304350</CreateTime>"
            + "<InfoType><![CDATA[unauthorized]]></InfoType><AuthorizerAppid><![CDATA[wxSTUBAPP123]]></AuthorizerAppid></xml>";
        postEncrypted(unauthXml, "1409304350", "yyyyyy").andExpect(status().isOk()).andExpect(content().string("success"));
        assertEquals("1", authorizerRow(TENANT_A).getStatus(), "unauthorized 后应解绑");
    }

    private WechatOpenAuthorizer authorizerRow(String tenantId) {
        return TenantHelper.ignore(() -> authorizerMapper.selectOne(new LambdaQueryWrapper<WechatOpenAuthorizer>()
            .eq(WechatOpenAuthorizer::getTenantId, tenantId)));
    }

    private ResultActions postEncrypted(String innerXml, String timestamp, String nonce) throws Exception {
        WXBizMsgCrypt crypt = new WXBizMsgCrypt(MSG_TOKEN, AES_KEY, APP_ID);
        String cipher = crypt.encrypt(WXBizMsgCrypt.genRandomStr(), innerXml);
        String signature = WXBizMsgCrypt.signature(MSG_TOKEN, timestamp, nonce, cipher);
        return postEncryptedRaw(cipher, timestamp, nonce, signature);
    }

    private ResultActions postEncrypted(String innerXml, String timestamp, String nonce, String forcedSignature) throws Exception {
        WXBizMsgCrypt crypt = new WXBizMsgCrypt(MSG_TOKEN, AES_KEY, APP_ID);
        String cipher = crypt.encrypt(WXBizMsgCrypt.genRandomStr(), innerXml);
        return postEncryptedRaw(cipher, timestamp, nonce, forcedSignature);
    }

    private ResultActions postEncryptedRaw(String cipher, String timestamp, String nonce, String signature) throws Exception {
        String outerXml = "<xml><AppId><![CDATA[" + APP_ID + "]]></AppId><Encrypt><![CDATA[" + cipher + "]]></Encrypt></xml>";
        return mockMvc.perform(post("/fawrs/wechatopen/notify")
            .queryParam("msg_signature", signature).queryParam("timestamp", timestamp).queryParam("nonce", nonce)
            .contentType(MediaType.TEXT_XML).content(outerXml.getBytes(StandardCharsets.UTF_8)));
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
        var request = switch (method) {
            case "POST" -> post(url);
            case "PUT" -> put(url);
            case "DELETE" -> delete(url);
            default -> get(url);
        };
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
     * 本地微信 API 桩：component_token/pre_auth_code/query_auth/authorizer_token 四端点
     */
    private static HttpServer startStub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/cgi-bin/component/api_component_token", exchange -> respond(exchange,
                "{\"component_access_token\":\"STUB-COMP-TOKEN\",\"expires_in\":7200}"));
            server.createContext("/cgi-bin/component/api_create_preauthcode", exchange -> respond(exchange,
                "{\"pre_auth_code\":\"STUB-PREAUTH-123\",\"expires_in\":600}"));
            server.createContext("/cgi-bin/component/api_query_auth", exchange -> respond(exchange,
                "{\"authorization_info\":{\"authorizer_appid\":\"wxSTUBAPP123\","
                    + "\"authorizer_access_token\":\"STUB-ACC-TOKEN\",\"expires_in\":7200,"
                    + "\"authorizer_refresh_token\":\"STUB-REF-TOKEN\","
                    + "\"func_info\":[{\"funcscope_category\":{\"id\":17}}]}}"));
            server.createContext("/cgi-bin/component/api_authorizer_token", exchange -> respond(exchange,
                "{\"authorizer_access_token\":\"STUB-ACC-TOKEN-2\",\"expires_in\":7200,"
                    + "\"authorizer_refresh_token\":\"STUB-REF-TOKEN-2\"}"));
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
