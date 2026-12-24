package org.dromara.fawrs;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.dromara.common.redis.utils.RedisUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.wechatopen.domain.WechatOpenAuthorizer;
import org.dromara.fawrs.wechatopen.mapper.WechatOpenAuthorizerMapper;
import org.dromara.fawrs.wechatopen.mapper.WechatOpenReleaseMapper;
import org.dromara.fawrs.wechatopen.service.WXBizMsgCrypt;
import org.dromara.fawrs.wechatopen.service.WechatOpenApiClient;
import org.dromara.fawrs.wechatopen.service.WechatOpenCrypto;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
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
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * M12 小程序代发真实链路（codemgmtReady）集成测试
 * 桩住微信代码管理 API（wxa/commit/submit_audit/get_auditstatus/undocodeaudit/release/get_qrcode/模板库），
 * 覆盖：commit 真实上传（ext_json 注入）→ submit_audit（item_list 组装）→ 审核通过事件（人工发布）→
 * release 发布 / 审核驳回事件 → rejected / 撤销审核 / autoRelease 自动发布 / 体验码 / 模板库核对
 */
@SpringBootTest(properties = {
    "fawrs.integration.mp.provider=wechat",
    "fawrs.integration.mp.wechat.component-app-id=" + WechatOpenReleaseRealIntegrationTest.APP_ID,
    "fawrs.integration.mp.wechat.component-app-secret=stub-secret",
    "fawrs.integration.mp.wechat.component-token=" + WechatOpenReleaseRealIntegrationTest.MSG_TOKEN,
    "fawrs.integration.mp.wechat.component-aes-key=" + WechatOpenReleaseRealIntegrationTest.AES_KEY,
    "fawrs.integration.mp.wechat.auth-redirect-uri=http://127.0.0.1/fawrs/wechatopen/landing",
    "fawrs.integration.mp.wechat.api-base=${stub.wx.release.api:http://127.0.0.1:1}",
    "fawrs.integration.mp.wechat.template-id=" + WechatOpenReleaseRealIntegrationTest.TEMPLATE_ID,
    "fawrs.integration.mp.wechat.release-api-base=https://api.test-fawrs.com"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class WechatOpenReleaseRealIntegrationTest {

    static final String APP_ID = "wxb11529c136998cb6";
    static final String MSG_TOKEN = "pamtest";
    static final String AES_KEY = "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFE";
    static final String TEMPLATE_ID = "TPL-9001";
    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String PLATFORM = "000000";
    private static final String TENANT_A = "100001";
    private static final String AUTHZ_APPID = "wxSTUBAPP123";
    private static final String AUTHZ_TOKEN = "STUB-AUTHZ-TOKEN";

    /** 桩收到的请求体（path → body），供断言 ext_json/item_list 组装 */
    private static final Map<String, String> STUB_BODIES = new ConcurrentHashMap<>();
    private static final HttpServer STUB = startStub();

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private WechatOpenAuthorizerMapper authorizerMapper;
    @Autowired
    private WechatOpenReleaseMapper releaseMapper;
    @Autowired
    private WechatOpenCrypto crypto;
    @Autowired
    private IntegrationProperties properties;

    @BeforeEach
    void seedAuthorizer() {
        STUB_BODIES.clear();
        RedisUtils.deleteObject(WechatOpenApiClient.COMPONENT_TOKEN_KEY);
        RedisUtils.setCacheObject(WechatOpenApiClient.TICKET_KEY, "ticket@@@STUB-RELEASE");
        TenantHelper.ignore(() -> {
            releaseMapper.delete(new LambdaQueryWrapper<org.dromara.fawrs.wechatopen.domain.WechatOpenRelease>()
                .eq(org.dromara.fawrs.wechatopen.domain.WechatOpenRelease::getTenantId, TENANT_A));
            authorizerMapper.delete(new LambdaQueryWrapper<WechatOpenAuthorizer>()
                .eq(WechatOpenAuthorizer::getTenantId, TENANT_A));
            WechatOpenAuthorizer row = new WechatOpenAuthorizer();
            row.setTenantId(TENANT_A);
            row.setAuthorizerAppid(AUTHZ_APPID);
            row.setAccessToken(crypto.encrypt(AUTHZ_TOKEN));
            row.setRefreshToken(crypto.encrypt("STUB-AUTHZ-REFRESH"));
            row.setStatus("0");
            row.setAuthTime(LocalDateTime.now());
            row.setCreateTime(LocalDateTime.now());
            authorizerMapper.insert(row);
            return null;
        });
    }

    @AfterAll
    static void cleanupRedis() {
        RedisUtils.deleteObject(WechatOpenApiClient.TICKET_KEY);
        RedisUtils.deleteObject(WechatOpenApiClient.COMPONENT_TOKEN_KEY);
    }

    @Test
    @DisplayName("代发真实全链：commit(ext_json 注入)→submit_audit(item_list)→审核通过事件→人工 release→released")
    void realReleaseFullFlow() throws Exception {
        String platformToken = login(PLATFORM, "admin", "admin123");
        saveBrand(platformToken);

        // 1. commit：真实上传代码（模板 + ext.json）
        JsonNode commit = call(platformToken, "POST", "/fawrs/platform/wechatopen/release/commit/" + TENANT_A, null);
        assertEquals(200, commit.get("code").asInt(), "commit 失败：" + commit);
        assertEquals("REAL-1.0.0", commit.at("/data/draftId").asText());
        assertEquals(TEMPLATE_ID, commit.at("/data/templateId").asText());
        String commitBody = STUB_BODIES.get("/wxa/commit");
        assertNotNull(commitBody, "桩应收到 commit");
        JsonNode commitJson = objectMapper.readTree(commitBody);
        assertEquals(TEMPLATE_ID, commitJson.get("template_id").asText());
        assertEquals("1.0.0", commitJson.get("user_version").asText());
        String extJson = commitJson.get("ext_json").asText();
        assertTrue(extJson.contains("\"tenantId\": \"" + TENANT_A + "\""), "ext.json 注入 tenantId：" + extJson);
        assertTrue(extJson.contains("https://api.test-fawrs.com"), "ext.json 注入 releaseApiBase：" + extJson);
        assertTrue(extJson.contains("测试品牌"), "ext.json 注入品牌：" + extJson);

        // 2. submit_audit：item_list 组装（页面 + 类目）
        JsonNode audit = call(platformToken, "POST", "/fawrs/platform/wechatopen/release/submit-audit/" + TENANT_A, null);
        assertEquals(200, audit.get("code").asInt(), "提审失败：" + audit);
        assertEquals("auditing", audit.at("/data/status").asText());
        assertEquals("123456", audit.at("/data/auditId").asText());
        String auditBody = STUB_BODIES.get("/wxa/submit_audit");
        assertNotNull(auditBody, "桩应收到 submit_audit");
        JsonNode item = objectMapper.readTree(auditBody).at("/item_list/0");
        assertEquals("pages/index/index", item.get("address").asText());
        assertEquals(1, item.get("first_id").asInt(), "类目应取桩第一项：" + item);

        // 3. 审核通过事件（autoRelease=false → 保持 auditing 待人工发布）
        postAuditEvent(true, null);
        JsonNode current = call(platformToken, "GET", "/fawrs/platform/wechatopen/release/current/" + TENANT_A, null);
        assertEquals("auditing", current.at("/data/status").asText(), "人工发布模式应停在 auditing");
        assertNull(STUB_BODIES.get("/wxa/release"), "人工发布模式不应自动 release");

        // 4. 审核状态实时查询（get_auditstatus）
        JsonNode auditStatus = call(platformToken, "GET", "/fawrs/platform/wechatopen/release/audit-status/" + TENANT_A, null);
        assertEquals(0, auditStatus.at("/data/status").asInt(), "桩状态 0=成功：" + auditStatus);

        // 5. 人工发布 → release 真实调用
        JsonNode publish = call(platformToken, "POST", "/fawrs/platform/wechatopen/release/publish/" + TENANT_A, null);
        assertEquals(200, publish.get("code").asInt(), "发布失败：" + publish);
        assertEquals("released", publish.at("/data/status").asText());
        assertNotNull(publish.at("/data/releaseTime").asText());
        assertTrue(STUB_BODIES.containsKey("/wxa/release"), "桩应收到 release");
        assertTrue(STUB_BODIES.get("/wxa/release").isEmpty() || "{}".equals(STUB_BODIES.get("/wxa/release")),
            "release 无业务参数：" + STUB_BODIES.get("/wxa/release"));

        // 6. 体验码（PNG base64）
        JsonNode qrcode = call(platformToken, "GET", "/fawrs/platform/wechatopen/release/qrcode/" + TENANT_A, null);
        assertEquals(200, qrcode.get("code").asInt());
        assertTrue(qrcode.at("/data/pngBase64").asText().length() > 8, "体验码 base64：" + qrcode);

        // 7. 模板库核对
        JsonNode templates = call(platformToken, "GET", "/fawrs/platform/wechatopen/templates", null);
        assertEquals(true, templates.at("/data/codemgmtReady").asBoolean());
        assertEquals(TEMPLATE_ID, templates.at("/data/configuredTemplateId").asText());
        assertTrue(templates.at("/data/templateList").isArray() && templates.at("/data/templateList").size() == 1,
            "模板库列表：" + templates);
    }

    @Test
    @DisplayName("审核驳回事件 → rejected 带原因；可重提审核")
    void auditRejectEvent() throws Exception {
        String platformToken = login(PLATFORM, "admin", "admin123");
        saveBrand(platformToken);
        call(platformToken, "POST", "/fawrs/platform/wechatopen/release/commit/" + TENANT_A, null);
        call(platformToken, "POST", "/fawrs/platform/wechatopen/release/submit-audit/" + TENANT_A, null);

        postAuditEvent(false, "类目资质不符，请补充《增值电信业务经营许可证》");
        JsonNode current = call(platformToken, "GET", "/fawrs/platform/wechatopen/release/current/" + TENANT_A, null);
        assertEquals("rejected", current.at("/data/status").asText());
        assertTrue(current.at("/data/rejectReason").asText().contains("类目资质"), "驳回原因透传：" + current);

        // rejected → 可重新提审
        JsonNode reAudit = call(platformToken, "POST", "/fawrs/platform/wechatopen/release/submit-audit/" + TENANT_A, null);
        assertEquals("auditing", reAudit.at("/data/status").asText(), "驳回后应可重提：" + reAudit);
    }

    @Test
    @DisplayName("撤销审核：undocodeaudit 真实调用 → draft 且 auditId 清空")
    void undoAudit() throws Exception {
        String platformToken = login(PLATFORM, "admin", "admin123");
        saveBrand(platformToken);
        call(platformToken, "POST", "/fawrs/platform/wechatopen/release/commit/" + TENANT_A, null);
        call(platformToken, "POST", "/fawrs/platform/wechatopen/release/submit-audit/" + TENANT_A, null);

        JsonNode undo = call(platformToken, "POST", "/fawrs/platform/wechatopen/release/undo-audit/" + TENANT_A, null);
        assertEquals(200, undo.get("code").asInt(), "撤销失败：" + undo);
        assertEquals("draft", undo.at("/data/status").asText());
        assertTrue(undo.at("/data/auditId").isNull(), "auditId 应清空：" + undo);
        assertNotNull(STUB_BODIES.get("/wxa/undocodeaudit"), "桩应收到 undocodeaudit");
    }

    @Test
    @DisplayName("autoRelease=true：审核通过事件 → 自动 release → released")
    void autoReleaseOnAuditSuccess() throws Exception {
        boolean origin = properties.getMp().getWechat().isAutoRelease();
        properties.getMp().getWechat().setAutoRelease(true);
        try {
            String platformToken = login(PLATFORM, "admin", "admin123");
            saveBrand(platformToken);
            call(platformToken, "POST", "/fawrs/platform/wechatopen/release/commit/" + TENANT_A, null);
            call(platformToken, "POST", "/fawrs/platform/wechatopen/release/submit-audit/" + TENANT_A, null);

            postAuditEvent(true, null);
            JsonNode current = call(platformToken, "GET", "/fawrs/platform/wechatopen/release/current/" + TENANT_A, null);
            assertEquals("released", current.at("/data/status").asText(), "autoRelease 应自动发布：" + current);
            assertNotNull(STUB_BODIES.get("/wxa/release"), "桩应收到自动 release");
        } finally {
            properties.getMp().getWechat().setAutoRelease(origin);
        }
    }

    // ---------- 内部 ----------

    private void saveBrand(String platformToken) throws Exception {
        JsonNode brand = call(platformToken, "PUT", "/fawrs/platform/wechatopen/brand/" + TENANT_A,
            "{\"brandName\":\"测试品牌\",\"logo\":\"https://cdn.example.com/logo.png\",\"themeColor\":\"#FF6600\"}");
        assertEquals(200, brand.get("code").asInt(), "品牌保存失败：" + brand);
    }

    private void postAuditEvent(boolean success, String reason) throws Exception {
        String inner = "<xml><ToUserName><![CDATA[gh_authorizer]]></ToUserName>"
            + "<FromUserName><![CDATA[system]]></FromUserName><CreateTime>1760000100</CreateTime>"
            + "<MsgType><![CDATA[event]]></MsgType>"
            + "<Event><![CDATA[" + (success ? "weapp_audit_success" : "weapp_audit_fail") + "]]></Event>"
            + (reason == null ? "" : "<Reason><![CDATA[" + reason + "]]></Reason>") + "</xml>";
        WXBizMsgCrypt crypt = new WXBizMsgCrypt(MSG_TOKEN, AES_KEY, APP_ID);
        String cipher = crypt.encrypt(WXBizMsgCrypt.genRandomStr(), inner);
        String ts = "1760000100";
        String nonce = "auditEvt";
        String signature = WXBizMsgCrypt.signature(MSG_TOKEN, ts, nonce, cipher);
        String outer = "<xml><AppId><![CDATA[" + APP_ID + "]]></AppId><Encrypt><![CDATA[" + cipher + "]]></Encrypt></xml>";
        mockMvc.perform(post("/fawrs/wechatopen/notify/" + AUTHZ_APPID)
                .queryParam("msg_signature", signature).queryParam("timestamp", ts).queryParam("nonce", nonce)
                .contentType(MediaType.TEXT_XML).content(outer.getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andExpect(content().string("success"));
    }

    private String login(String tenantId, String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                .header("clientid", ADMIN_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"tenantId\":\"" + tenantId + "\",\"username\":\"" + username + "\",\"password\":\""
                    + password + "\",\"clientId\":\"" + ADMIN_CLIENT_ID + "\",\"grantType\":\"password\"}")
                    .getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, root.get("code").asInt(), "登录失败：" + root);
        return root.at("/data/access_token").asText();
    }

    private JsonNode call(String token, String method, String url, String body) throws Exception {
        var request = switch (method) {
            case "POST" -> post(url);
            case "PUT" -> put(url);
            default -> get(url);
        };
        HttpHeaders headers = new HttpHeaders();
        headers.add("clientid", ADMIN_CLIENT_ID);
        headers.add("Authorization", "Bearer " + token);
        request.headers(headers);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body.getBytes(StandardCharsets.UTF_8));
        }
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /**
     * 本地微信代码管理 API 桩（记录请求体供断言；get_qrcode 返回伪 PNG 字节）
     */
    private static HttpServer startStub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/cgi-bin/component/api_component_token", exchange -> respond(exchange,
                "{\"component_access_token\":\"STUB-COMP-TOKEN\",\"expires_in\":7200}"));
            server.createContext("/wxa/commit", exchange -> respond(exchange, "{\"errcode\":0,\"errmsg\":\"ok\"}"));
            server.createContext("/wxa/get_category", exchange -> respond(exchange,
                "{\"errcode\":0,\"category_list\":[{\"first_id\":1,\"first_name\":\"商家自营\",\"second_id\":2,\"second_name\":\"鞋靴\"}]}"));
            server.createContext("/wxa/get_page", exchange -> respond(exchange,
                "{\"errcode\":0,\"page_list\":[\"pages/index/index\"]}"));
            server.createContext("/wxa/submit_audit", exchange -> respond(exchange,
                "{\"errcode\":0,\"auditid\":123456}"));
            server.createContext("/wxa/get_auditstatus", exchange -> respond(exchange,
                "{\"errcode\":0,\"status\":0,\"reason\":\"\"}"));
            server.createContext("/wxa/undocodeaudit", exchange -> respond(exchange, "{\"errcode\":0,\"errmsg\":\"ok\"}"));
            server.createContext("/wxa/release", exchange -> respond(exchange, "{\"errcode\":0,\"errmsg\":\"ok\"}"));
            server.createContext("/wxa/gettemplatedraftlist", exchange -> respond(exchange,
                "{\"errcode\":0,\"draft_list\":[{\"draft_id\":101,\"user_version\":\"1.0.0\"}]}"));
            server.createContext("/wxa/gettemplatelist", exchange -> respond(exchange,
                "{\"errcode\":0,\"template_list\":[{\"template_id\":\"" + TEMPLATE_ID + "\",\"user_version\":\"1.0.0\"}]}"));
            server.createContext("/wxa/get_qrcode", WechatOpenReleaseRealIntegrationTest::respondPng);
            server.start();
            System.setProperty("stub.wx.release.api", "http://127.0.0.1:" + server.getAddress().getPort());
            return server;
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, String json) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        STUB_BODIES.put(path, body);
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void respondPng(com.sun.net.httpserver.HttpExchange exchange) throws IOException {
        byte[] png = new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4};
        exchange.getResponseHeaders().set("Content-Type", "image/png");
        exchange.sendResponseHeaders(200, png.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(png);
        }
    }
}
