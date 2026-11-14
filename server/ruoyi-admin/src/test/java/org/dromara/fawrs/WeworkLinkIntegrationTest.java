package org.dromara.fawrs;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.dromara.common.redis.utils.RedisUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper;
import org.dromara.fawrs.qrcode.service.QrcodeSignService;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.qrcode.service.WeworkApiClient;
import org.dromara.fawrs.wechatopen.service.WXBizMsgCrypt;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 真实企微链路集成测试（M11.8，WECHAT-COM-MAPPING.md）
 * HTTP 桩（127.0.0.1:18099，application-test.yml wework-api-base 指向）模拟企微 API：
 * gettoken/getuserinfo/send_welcome_msg
 * 矩阵：回调 URL 验证（echostr 解密还原）→ 回调事件（验签解密→欢迎语推送+token 缓存）→
 * OAuth 领奖（落地页企微 UA 直达→claim 302 授权→回跳换 uid 自动绑定→领奖页→领取成功）
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-qrreport-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-qrreport-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class WeworkLinkIntegrationTest {

    private static final String CLIENT_ID = "fawrsapp";
    private static final String TENANT_A = "100001";
    private static final String BARCODE1 = "690000000001";
    private static final long ACTIVITY_ID = 900001L;
    private static final String CORP_ID = "wwtest1234567890";
    private static final String CALLBACK_TOKEN = "cbTokenTest123";
    private static final String CALLBACK_AES_KEY = "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFG"; // 43 位
    private static final String EXTERNAL_UID = "wm-real-001";

    private static HttpServer stub;
    private static final List<String> STUB_REQUESTS = new CopyOnWriteArrayList<>();

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private TenantWeworkConfigService configService;
    @Autowired
    private QrcodeUniqueCodeMapper uniqueCodeMapper;
    @Autowired
    private QrcodeActivityMapper activityMapper;
    @Autowired
    private QrcodeWeworkBindMapper weworkBindMapper;
    @Autowired
    private QrcodeSignService signService;

    @BeforeAll
    static void startStub() throws IOException {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 18099), 0);
        stub.createContext("/cgi-bin/gettoken", exchange -> respond(exchange,
            "{\"errcode\":0,\"access_token\":\"STUB_TOKEN_1\",\"expires_in\":7200}"));
        stub.createContext("/cgi-bin/auth/getuserinfo", exchange -> respond(exchange,
            "{\"errcode\":0,\"external_userid\":\"" + EXTERNAL_UID + "\"}"));
        stub.createContext("/cgi-bin/externalcontact/send_welcome_msg", exchange -> respond(exchange,
            "{\"errcode\":0,\"errmsg\":\"ok\"}"));
        stub.start();
    }

    @AfterAll
    static void stopStub() {
        if (stub != null) {
            stub.stop(0);
        }
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, String body) throws IOException {
        String requestLine = exchange.getRequestMethod() + " " + exchange.getRequestURI()
            + " " + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        STUB_REQUESTS.add(requestLine);
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json;charset=UTF-8");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    @BeforeEach
    void resetStub() {
        STUB_REQUESTS.clear();
        RedisUtils.deleteObject(WeworkApiClient.TOKEN_KEY_PREFIX + TENANT_A);
        // 全要素 wework 配置（消息链路+红包凭证）
        configService.save(TENANT_A, "wework", CORP_ID, "corp-secret-test", "1600000001", "v3key-test",
            null, "http://img/contact.png", null, "1000001", CALLBACK_TOKEN, CALLBACK_AES_KEY);
    }

    // ---------- 工具 ----------

    private WXBizMsgCrypt crypt() {
        return new WXBizMsgCrypt(CALLBACK_TOKEN, CALLBACK_AES_KEY, CORP_ID);
    }

    private String signOf(String uniqueValue) {
        return TenantHelper.dynamic(TENANT_A, () -> signService.sign(TENANT_A, uniqueValue, ACTIVITY_ID));
    }

    private void seedActivityAndReportedCode(String uniqueValue) throws Exception {
        TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeActivity activity = new QrcodeActivity();
            activity.setId(ACTIVITY_ID);
            activity.setTenantId(TENANT_A);
            activity.setName("企微链路测试");
            activity.setStatus(QrcodeActivity.STATUS_ENABLED);
            activity.setClaimStartTime(LocalDateTime.now().minusDays(1));
            activity.setClaimEndTime(LocalDateTime.now().plusDays(30));
            activity.setRewardRule("{\"type\":\"fixed\",\"amountFen\":100}");
            activity.setPerUserLimit(1);
            activity.setBudgetLimitFen(0L);
            activity.setBudgetUsedFen(0L);
            activity.setDelFlag("0");
            activity.setCreateTime(LocalDateTime.now());
            activityMapper.insert(activity);
            QrcodeUniqueCode code = new QrcodeUniqueCode();
            code.setTenantId(TENANT_A);
            code.setUniqueValue(uniqueValue);
            code.setBarcode(BARCODE1);
            code.setSeqNum(1L);
            code.setSeqLen(4);
            code.setActivityId(ACTIVITY_ID);
            code.setBatchId(900001L);
            code.setStatus(QrcodeUniqueCode.STATUS_UNREPORTED);
            code.setCreateTime(LocalDateTime.now());
            uniqueCodeMapper.insert(code);
        });
        // 门店上报翻码
        MvcResult login = mockMvc.perform(post("/store-api/auth/login").header("clientid", CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identity\":\"store\",\"code\":\"S001\",\"password\":\"123456\"}".getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        String token = objectMapper.readTree(login.getResponse().getContentAsString(StandardCharsets.UTF_8))
            .at("/data/access_token").asText();
        MvcResult submit = mockMvc.perform(post("/store-api/sale/submit").header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                .content(("{\"requestId\":\"wl-req-" + uniqueValue + "\",\"items\":[{\"barcode\":\"" + BARCODE1
                    + "\",\"qty\":1,\"uniqueValues\":[\"" + uniqueValue + "\"]}]}").getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        assertEquals(200, objectMapper.readTree(submit.getResponse().getContentAsString(StandardCharsets.UTF_8))
            .get("code").asInt(), "上报失败");
    }

    // ---------- 用例 ----------

    @Test
    @DisplayName("回调 URL 验证：验签通过 echostr 解密原样返回；错签名 500")
    void callbackVerify() throws Exception {
        WXBizMsgCrypt crypt = crypt();
        String timestamp = "1700000001";
        String nonce = "nonceABC";
        String echostr = crypt.encrypt(WXBizMsgCrypt.genRandomStr(), "echo-verify-ok");
        String signature = WXBizMsgCrypt.signature(CALLBACK_TOKEN, timestamp, nonce, echostr);

        MvcResult ok = mockMvc.perform(get("/fawrs/qrcode/wework/callback")
                .param("tenantId", TENANT_A).param("msg_signature", signature)
                .param("timestamp", timestamp).param("nonce", nonce).param("echostr", echostr))
            .andExpect(status().isOk()).andReturn();
        assertEquals("echo-verify-ok", ok.getResponse().getContentAsString(StandardCharsets.UTF_8), "echostr 明文还原");

        String wrongSign = WXBizMsgCrypt.signature("wrong", timestamp, nonce, echostr);
        MvcResult bad = mockMvc.perform(get("/fawrs/qrcode/wework/callback")
                .param("tenantId", TENANT_A).param("msg_signature", wrongSign)
                .param("timestamp", timestamp).param("nonce", nonce).param("echostr", echostr))
            .andExpect(status().isOk()).andReturn();
        JsonNode badJson = objectMapper.readTree(bad.getResponse().getContentAsString(StandardCharsets.UTF_8));
        org.junit.jupiter.api.Assertions.assertNotEquals(200, badJson.get("code").asInt(), "错签名应拒绝");
    }

    @Test
    @DisplayName("回调事件：验签解密 add_external_contact → 欢迎语推送（token 缓存只取一次）")
    void callbackEventWelcome() throws Exception {
        WXBizMsgCrypt crypt = crypt();
        String timestamp = "1700000002";
        String nonce = "nonceEVT";
        String eventXml = "<xml><ToUserName><![CDATA[" + CORP_ID + "]]></ToUserName>"
            + "<ChangeType><![CDATA[add_external_contact]]></ChangeType>"
            + "<ExternalUserID><![CDATA[" + EXTERNAL_UID + "]]></ExternalUserID>"
            + "<WelcomeCode><![CDATA[wc-test-001]]></WelcomeCode></xml>";
        String postXml = crypt.encryptMsg(eventXml, timestamp, nonce);
        String signature = WXBizMsgCrypt.signature(CALLBACK_TOKEN, timestamp, nonce,
            WXBizMsgCrypt.extractEncrypt(postXml));

        MvcResult result = mockMvc.perform(post("/fawrs/qrcode/wework/callback")
                .param("tenantId", TENANT_A).param("msg_signature", signature)
                .param("timestamp", timestamp).param("nonce", nonce)
                .contentType(MediaType.TEXT_XML).content(postXml.getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        assertEquals("success", result.getResponse().getContentAsString(StandardCharsets.UTF_8));

        long gettokenHits = STUB_REQUESTS.stream().filter(r -> r.contains("/cgi-bin/gettoken")).count();
        assertEquals(1, gettokenHits, "gettoken 只取一次：" + STUB_REQUESTS);
        long welcomeHits = STUB_REQUESTS.stream().filter(r -> r.contains("send_welcome_msg")).count();
        assertEquals(1, welcomeHits, "欢迎语推送一次：" + STUB_REQUESTS);
        String welcomeReq = STUB_REQUESTS.stream().filter(r -> r.contains("send_welcome_msg")).findFirst().orElseThrow();
        assertTrue(welcomeReq.contains("wc-test-001"), "欢迎语带 welcome_code：" + welcomeReq);
        assertTrue(welcomeReq.contains("access_token=STUB_TOKEN_1"), "用缓存 token：" + welcomeReq);
    }

    @Test
    @DisplayName("OAuth 领奖全链：企微 UA 落地页直达 → claim 302 授权 → 回跳自动绑定 → 领奖页 → 领取成功")
    void oauthClaimFlow() throws Exception {
        seedActivityAndReportedCode(BARCODE1 + "0001");
        String s = signOf(BARCODE1 + "0001");

        // 企微内打开落地页 → 直达领取按钮（真实链路无 Mock 按钮）
        MvcResult landing = mockMvc.perform(get("/fawrs/qrcode/r")
                .param("c", BARCODE1 + "0001").param("s", s)
                .header("User-Agent", "Mozilla/5.0 (iPhone) wxwork/4.1 MicroMessenger"))
            .andExpect(status().isOk()).andReturn();
        String landingHtml = landing.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(landingHtml.contains("点击领取奖励"), landingHtml);
        assertTrue(landingHtml.contains("/fawrs/qrcode/claim"), landingHtml);

        // claim 无 uid → 302 企微授权（corpid/agentid/state 齐全）
        MvcResult claim = mockMvc.perform(get("/fawrs/qrcode/claim")
                .param("c", BARCODE1 + "0001").param("s", s))
            .andExpect(status().isOk()).andReturn();
        String claimHtml = claim.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(claimHtml.contains("open.weixin.qq.com/connect/oauth2/authorize"), claimHtml);
        assertTrue(claimHtml.contains("appid=" + CORP_ID), claimHtml);
        assertTrue(claimHtml.contains("agentid=1000001"), claimHtml);
        assertTrue(claimHtml.contains("state=" + BARCODE1 + "0001." + s), claimHtml);

        // OAuth 回跳：code 换 external_userid → 自动绑定 → 领奖页可领
        MvcResult callback = mockMvc.perform(get("/fawrs/qrcode/wework/oauth")
                .param("code", "stub-oauth-code").param("state", BARCODE1 + "0001." + s))
            .andExpect(status().isOk()).andReturn();
        String callbackHtml = callback.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(callbackHtml.contains("立即领取"), callbackHtml);
        String userinfoReq = STUB_REQUESTS.stream().filter(r -> r.contains("getuserinfo")).findFirst().orElseThrow();
        assertTrue(userinfoReq.contains("code=stub-oauth-code"), userinfoReq);
        TenantHelper.dynamic(TENANT_A, () -> {
            long bound = weworkBindMapper.selectCount(new LambdaQueryWrapper<QrcodeWeworkBind>()
                .eq(QrcodeWeworkBind::getExternalUserid, EXTERNAL_UID));
            assertEquals(1, bound, "自动绑定落库");
        });

        // 领取成功（红包通道契约先行降级 Mock）
        MvcResult done = mockMvc.perform(post("/fawrs/qrcode/claim/do")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("c", BARCODE1 + "0001").param("s", s).param("uid", EXTERNAL_UID))
            .andExpect(status().isOk()).andReturn();
        assertTrue(done.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("领取成功"));
        TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeUniqueCode code = uniqueCodeMapper.selectOne(new LambdaQueryWrapper<QrcodeUniqueCode>()
                .eq(QrcodeUniqueCode::getUniqueValue, BARCODE1 + "0001"));
            assertEquals(QrcodeUniqueCode.STATUS_CLAIMED, code.getStatus());
        });
    }

    @Test
    @DisplayName("微信（非企微）UA 落地页：真实「联系我」二维码引导")
    void wechatUaShowsContactQr() throws Exception {
        seedActivityAndReportedCode(BARCODE1 + "0002");
        String s = signOf(BARCODE1 + "0002");
        MvcResult landing = mockMvc.perform(get("/fawrs/qrcode/r")
                .param("c", BARCODE1 + "0002").param("s", s)
                .header("User-Agent", "Mozilla/5.0 (iPhone) MicroMessenger/8.0"))
            .andExpect(status().isOk()).andReturn();
        String html = landing.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(html.contains("http://img/contact.png"), "展示联系我二维码：" + html);
        assertTrue(html.contains("长按二维码领取现金奖励"), html);
    }
}
