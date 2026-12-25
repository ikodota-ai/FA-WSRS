package org.dromara.fawrs;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.dromara.common.redis.utils.RedisUtils;
import org.dromara.fawrs.qrcode.dto.WeworkConfigBody;
import org.dromara.fawrs.qrcode.gateway.RedpackResult;
import org.dromara.fawrs.qrcode.gateway.RedpackService;
import org.dromara.fawrs.qrcode.gateway.RedpackStatus;
import org.dromara.fawrs.qrcode.service.QrcodeSignService;
import org.dromara.fawrs.qrcode.service.QrcodeContactWayService;
import org.dromara.fawrs.qrcode.service.QrcodeCustomerService;
import org.dromara.fawrs.qrcode.service.QrcodeCustomerSessionService;
import org.dromara.fawrs.qrcode.service.QrcodeLandingService;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.qrcode.service.WeworkApiClient;
import org.dromara.fawrs.wechatopen.service.WXBizMsgCrypt;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-qrreport-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-qrreport-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class WeworkClaimIntentIntegrationTest {

    private static final String TENANT_A = "100001";
    private static final String CORP_ID = "wwclaimintent0001";
    private static final String CALLBACK_TOKEN = "cbClaimIntentToken";
    private static final String CALLBACK_AES_KEY = "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFG";
    private static final String UNIQUE_VALUE = "SYCLAIM000001";
    private static final String EXTERNAL_UID = "wm-claim-intent-1";

    private static HttpServer stub;
    private static final List<String> STUB_REQUESTS = new CopyOnWriteArrayList<>();
    private static volatile boolean failContactWay;
    private static volatile String externalContactBody;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private TenantWeworkConfigService configService;
    @Autowired
    private QrcodeSignService signService;
    @Autowired
    private QrcodeContactWayService contactWayService;
    @Autowired
    private QrcodeLandingService landingService;
    @Autowired
    private QrcodeCustomerService customerService;
    @Autowired
    private QrcodeCustomerSessionService customerSessionService;

    @MockitoBean
    private RedpackService redpackService;

    @BeforeAll
    static void startStub() throws IOException {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 18099), 0);
        stub.createContext("/cgi-bin/gettoken", exchange -> respond(exchange,
            "{\"errcode\":0,\"access_token\":\"STUB_TOKEN_INTENT\",\"expires_in\":7200}"));
        stub.createContext("/cgi-bin/externalcontact/add_contact_way", exchange -> {
            if (failContactWay) {
                respond(exchange, "{\"errcode\":40001,\"errmsg\":\"stub contact way failure\"}");
            } else {
                respond(exchange, "{\"errcode\":0,\"config_id\":\"cfg-temp-1\","
                    + "\"qr_code\":\"https://img.test/dynamic-qr.png\"}");
            }
        });
        stub.createContext("/cgi-bin/externalcontact/get", exchange ->
            respond(exchange, externalContactBody));
        stub.createContext("/cgi-bin/externalcontact/send_welcome_msg", exchange -> respond(exchange,
            "{\"errcode\":0,\"errmsg\":\"ok\"}"));
        stub.createContext("/cgi-bin/externalcontact/convert_to_openid", exchange -> respond(exchange,
            "{\"errcode\":0,\"openid\":\"o-claim-intent-001\"}"));
        stub.start();
    }

    @AfterAll
    static void stopStub() {
        if (stub != null) {
            stub.stop(0);
        }
    }

    @BeforeEach
    void setUp() {
        STUB_REQUESTS.clear();
        failContactWay = false;
        externalContactBody = "{\"errcode\":0,\"external_contact\":{\"external_userid\":\""
            + EXTERNAL_UID + "\",\"unionid\":\"union-claim-intent-1\"},"
            + "\"follow_user\":[{\"userid\":\"STAFF_A\"}]}";
        doNothing().when(redpackService).assertReady(anyString());
        when(redpackService.send(any())).thenReturn(
            new RedpackResult(RedpackStatus.SUCCESS, "MOCK-INTENT-ORDER", null, null));
        RedisUtils.deleteObject(WeworkApiClient.TOKEN_KEY_PREFIX + TENANT_A);
        configService.save(TENANT_A, new WeworkConfigBody("wework", CORP_ID, "corp-secret", "1600000001",
            "v3key-test", null, "https://img.test/fixed-qr.png", null, "1000001",
            CALLBACK_TOKEN, CALLBACK_AES_KEY, "wm-contact-user", null, null, null, null));
    }

    @Test
    void callbackBindsCodeByStateAndReissuesNoWelcomeOnDuplicateDelivery() throws Exception {
        seedReportedCode(UNIQUE_VALUE);
        String sign = signService.sign(TENANT_A, UNIQUE_VALUE, 900001L);

        var landing = landingService.landing(UNIQUE_VALUE, sign, "127.0.0.1", "JUnit");
        assertEquals("https://img.test/dynamic-qr.png", landing.contactQrUrl());

        List<String> contactRequests = requestsTo("/cgi-bin/externalcontact/add_contact_way");
        assertEquals(1, contactRequests.size(), contactRequests.toString());
        String requestBody = bodyOf(contactRequests.get(0));
        String state = objectMapper.readTree(requestBody).path("state").asText();
        assertTrue(state.length() >= 32, requestBody);

        postAddContactEvent(state, EXTERNAL_UID, "WELCOME-INTENT-1");
        assertEquals(1, bindCount(EXTERNAL_UID), "state 必须绑定到对应溯源码");
        assertEquals("ADDED", intentStatus());

        List<String> welcomeRequests = requestsTo("/cgi-bin/externalcontact/send_welcome_msg");
        assertEquals(1, welcomeRequests.size(), welcomeRequests.toString());
        String welcomeBody = bodyOf(welcomeRequests.get(0));
        assertTrue(welcomeBody.contains("/fawrs/qrcode/claim/ticket?token="), welcomeBody);
        String ticketUrl = extractTicketUrl(welcomeBody);
        String token = ticketUrl.substring(ticketUrl.indexOf("token=") + "token=".length());

        MvcResult ticketPage = mockMvc.perform(get(ticketUrl)).andReturn();
        String ticketHtml = ticketPage.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(ticketHtml.contains("确认领取"), ticketHtml);

        MvcResult claimResult = mockMvc.perform(post("/fawrs/qrcode/claim/do")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("token", token))
            .andReturn();
        String claimHtml = claimResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(claimHtml.contains("领取成功"), claimHtml);
        assertEquals("2", codeStatus());

        postAddContactEvent(state, EXTERNAL_UID, "WELCOME-INTENT-2");
        assertEquals(1, bindCount(EXTERNAL_UID), "重复回调不得重复绑定");
        assertEquals(1, requestsTo("/cgi-bin/externalcontact/send_welcome_msg").size(),
            "重复回调不得重复发送欢迎语");
    }

    @Test
    void forgedStateDoesNotBindOrSendWelcome() throws Exception {
        seedReportedCode(UNIQUE_VALUE);
        postAddContactEvent("forged-state", EXTERNAL_UID, "WELCOME-FORGED");

        assertEquals(0, bindCount(EXTERNAL_UID));
        assertEquals(0, requestsTo("/cgi-bin/externalcontact/send_welcome_msg").size(),
            "伪造 state 不得触发欢迎语");
    }

    @Test
    void landingRefreshReusesUnexpiredIntentAndContactQr() throws Exception {
        seedReportedCode(UNIQUE_VALUE);
        String sign = signService.sign(TENANT_A, UNIQUE_VALUE, 900001L);

        landingService.landing(UNIQUE_VALUE, sign, "127.0.0.1", "JUnit");
        landingService.landing(UNIQUE_VALUE, sign, "127.0.0.1", "JUnit");

        assertEquals(1, intentCount());
        assertEquals(1, requestsTo("/cgi-bin/externalcontact/add_contact_way").size());
    }

    @Test
    void ownerSpecificContactWayUsesOnlyClaimOwnerAndPersistsIntent() throws Exception {
        seedReportedCode(UNIQUE_VALUE);
        jdbcTemplate.update("update salesperson set wecom_userid = 'STAFF_A' where id = 900001");
        Long codeId = jdbcTemplate.queryForObject(
            "select id from qrcode_unique_code where unique_value = ?", Long.class, UNIQUE_VALUE);
        QrcodeUniqueCode code = new QrcodeUniqueCode();
        code.setId(codeId);
        code.setTenantId(TENANT_A);
        code.setActivityId(900001L);
        code.setUniqueValue(UNIQUE_VALUE);

        contactWayService.createOrReuse(code, 900001L);

        List<String> requests = requestsTo("/cgi-bin/externalcontact/add_contact_way");
        assertEquals(1, requests.size(), requests.toString());
        var requestJson = objectMapper.readTree(bodyOf(requests.get(0)));
        assertEquals(1, requestJson.path("user").size(), requestJson.toString());
        assertEquals("STAFF_A", requestJson.path("user").get(0).asText());
        assertEquals(900001L, jdbcTemplate.queryForObject(
            "select claim_salesperson_id from qrcode_add_intent where code_id = ? order by id desc limit 1",
            Long.class, codeId));
    }

    @Test
    void landingWithStaffCheckUsesClaimOwnerContactWay() throws Exception {
        seedReportedCode(UNIQUE_VALUE);
        jdbcTemplate.update("update qrcode_activity set wecom_staff_check = '1' where id = 900001");
        jdbcTemplate.update("update salesperson set wecom_userid = 'STAFF_A' where id = 900001");
        Long codeId = jdbcTemplate.queryForObject(
            "select id from qrcode_unique_code where unique_value = ?", Long.class, UNIQUE_VALUE);
        jdbcTemplate.update("update qrcode_unique_code set claim_salesperson_id = ? where id = ?",
            900001L, codeId);
        String sign = signService.sign(TENANT_A, UNIQUE_VALUE, 900001L);

        var landing = landingService.landing(UNIQUE_VALUE, sign, "127.0.0.1", "JUnit");

        assertEquals("https://img.test/dynamic-qr.png", landing.contactQrUrl());
        List<String> requests = requestsTo("/cgi-bin/externalcontact/add_contact_way");
        assertEquals(1, requests.size(), requests.toString());
        var requestJson = objectMapper.readTree(bodyOf(requests.get(0)));
        assertEquals(1, requestJson.path("user").size(), requestJson.toString());
        assertEquals("STAFF_A", requestJson.path("user").get(0).asText());
        assertEquals(900001L, jdbcTemplate.queryForObject(
            "select claim_salesperson_id from qrcode_add_intent where code_id = ? order by id desc limit 1",
            Long.class, codeId));
    }

    @Test
    void contactWayFailureFallsBackToOwnerStaticQrAndAsksCustomerToRescan() throws Exception {
        seedReportedCode(UNIQUE_VALUE);
        jdbcTemplate.update("update qrcode_activity set wecom_staff_check = '1' where id = 900001");
        jdbcTemplate.update("update salesperson set wecom_userid = 'STAFF_A', "
            + "wecom_qr_url = 'https://img.test/staff-a-qr.png' where id = 900001");
        Long codeId = jdbcTemplate.queryForObject(
            "select id from qrcode_unique_code where unique_value = ?", Long.class, UNIQUE_VALUE);
        jdbcTemplate.update("update qrcode_unique_code set claim_salesperson_id = ? where id = ?",
            900001L, codeId);
        failContactWay = true;
        String sign = signService.sign(TENANT_A, UNIQUE_VALUE, 900001L);

        var landing = landingService.landing(UNIQUE_VALUE, sign, "127.0.0.1", "JUnit");

        assertEquals("https://img.test/staff-a-qr.png", landing.contactQrUrl());
        assertTrue(landing.detail().contains("重新扫"), landing.detail());
    }

    @Test
    void identifiedCustomerNotFollowingOwnerSeesOwnerQrInsteadOfClaimAction() throws Exception {
        seedReportedCode(UNIQUE_VALUE);
        jdbcTemplate.update("update qrcode_activity set wecom_staff_check = '1' where id = 900001");
        jdbcTemplate.update("update salesperson set wecom_userid = 'STAFF_A' where id = 900001");
        Long codeId = jdbcTemplate.queryForObject(
            "select id from qrcode_unique_code where unique_value = ?", Long.class, UNIQUE_VALUE);
        jdbcTemplate.update("update qrcode_unique_code set claim_salesperson_id = ? where id = ?",
            900001L, codeId);
        externalContactBody = "{\"errcode\":0,\"external_contact\":{\"external_userid\":\""
            + EXTERNAL_UID + "\"},\"follow_user\":[{\"userid\":\"STAFF_B\"}]}";
        var customer = customerService.ensureCustomer(TENANT_A, EXTERNAL_UID, null, "TEST");
        String sessionId = customerSessionService.createSession(
            customer.getId(), TENANT_A, customer.getExternalUseridHash());
        String sign = signService.sign(TENANT_A, UNIQUE_VALUE, 900001L);

        var landing = landingService.landing(UNIQUE_VALUE, sign, sessionId, "127.0.0.1", "JUnit");

        assertNull(landing.actionUrl(), "未添加归属员工时不得直接展示领取按钮");
        assertEquals("https://img.test/dynamic-qr.png", landing.contactQrUrl());
        assertEquals(1, requestsTo("/cgi-bin/externalcontact/get").size());
        var contactRequest = objectMapper.readTree(bodyOf(
            requestsTo("/cgi-bin/externalcontact/add_contact_way").get(0)));
        assertEquals("STAFF_A", contactRequest.path("user").get(0).asText());
    }

    @Test
    void identifiedCustomerFollowingOwnerSeesClaimAction() throws Exception {
        seedReportedCode(UNIQUE_VALUE);
        jdbcTemplate.update("update qrcode_activity set wecom_staff_check = '1' where id = 900001");
        jdbcTemplate.update("update salesperson set wecom_userid = 'STAFF_A' where id = 900001");
        Long codeId = jdbcTemplate.queryForObject(
            "select id from qrcode_unique_code where unique_value = ?", Long.class, UNIQUE_VALUE);
        jdbcTemplate.update("update qrcode_unique_code set claim_salesperson_id = ? where id = ?",
            900001L, codeId);
        var customer = customerService.ensureCustomer(TENANT_A, EXTERNAL_UID, null, "TEST");
        String sessionId = customerSessionService.createSession(
            customer.getId(), TENANT_A, customer.getExternalUseridHash());
        String sign = signService.sign(TENANT_A, UNIQUE_VALUE, 900001L);

        var landing = landingService.landing(UNIQUE_VALUE, sign, sessionId, "127.0.0.1", "JUnit");

        assertTrue(landing.actionUrl() != null && landing.actionUrl().contains("/fawrs/qrcode/claim"),
            landing.actionUrl());
        assertNull(landing.contactQrUrl());
    }

    @Test
    void staffCheckWithoutOwnerDoesNotUsePublicContactWay() throws Exception {
        seedReportedCode(UNIQUE_VALUE);
        jdbcTemplate.update("update qrcode_activity set wecom_staff_check = '1' where id = 900001");
        String sign = signService.sign(TENANT_A, UNIQUE_VALUE, 900001L);

        var landing = landingService.landing(UNIQUE_VALUE, sign, "127.0.0.1", "JUnit");

        assertNull(landing.contactQrUrl());
        assertTrue(landing.title().contains("归属员工"), landing.title());
        assertEquals(0, requestsTo("/cgi-bin/externalcontact/add_contact_way").size());
    }

    @Test
    void expiredIntentCannotBind() throws Exception {
        seedReportedCode(UNIQUE_VALUE);
        String state = createIntentState();
        jdbcTemplate.update("update qrcode_add_intent set expire_time = ? where tenant_id = ?",
            LocalDateTime.now().minusMinutes(1), TENANT_A);

        QrcodeContactWayService.BindOutcome outcome = contactWayService.bindByState(
            TENANT_A, state, EXTERNAL_UID);

        assertNull(outcome);
        assertEquals(0, allBindCount());
        assertEquals("EXPIRED", intentStatus());
    }

    @Test
    void stateFromTenantACannotBindInTenantB() throws Exception {
        seedReportedCode(UNIQUE_VALUE);
        String state = createIntentState();

        QrcodeContactWayService.BindOutcome outcome = contactWayService.bindByState(
            "100002", state, EXTERNAL_UID);

        assertNull(outcome);
        assertEquals(0, allBindCount());
        assertEquals("CREATED", intentStatus());
    }

    @Test
    void legacyCsuAndUidCannotClaimInWeworkMode() throws Exception {
        seedReportedCode(UNIQUE_VALUE);
        String sign = signService.sign(TENANT_A, UNIQUE_VALUE, 900001L);
        jdbcTemplate.update("insert into qrcode_wework_bind "
            + "(tenant_id, code_id, unique_value, external_userid, create_time) "
            + "values (?, (select id from qrcode_unique_code where unique_value = ?), ?, ?, ?)",
            TENANT_A, UNIQUE_VALUE, UNIQUE_VALUE, EXTERNAL_UID, LocalDateTime.now());

        MvcResult result = mockMvc.perform(post("/fawrs/qrcode/claim/do")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("c", UNIQUE_VALUE).param("s", sign).param("uid", EXTERNAL_UID))
            .andReturn();
        String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(html.contains("领取凭证") || html.contains("欢迎语"), html);
        assertEquals("1", codeStatus(), "缺少签名票据不得改变码状态");
    }

    @Test
    void mockAddIsForbiddenInWeworkMode() throws Exception {
        seedReportedCode(UNIQUE_VALUE);
        String sign = signService.sign(TENANT_A, UNIQUE_VALUE, 900001L);

        MvcResult result = mockMvc.perform(get("/fawrs/qrcode/wework/mock-add")
                .param("c", UNIQUE_VALUE).param("s", sign))
            .andReturn();
        String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(html.contains("当前为企业微信正式通道") || html.contains("不可使用演示"), html);
        assertEquals(0, allBindCount(), "不得创建 Mock 绑定");
    }

    private void seedReportedCode(String uniqueValue) {
        jdbcTemplate.update("insert into qrcode_activity "
            + "(id, tenant_id, name, status, claim_start_time, claim_end_time, reward_rule, per_user_limit, "
            + "budget_limit_fen, budget_used_fen, del_flag, create_time) "
            + "values (900001, ?, '临时加微测试', '1', ?, ?, ?, 1, 0, 0, '0', ?)",
            TENANT_A, LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(30),
            "{\"type\":\"fixed\",\"amountFen\":100}", LocalDateTime.now());
        jdbcTemplate.update("insert into qrcode_unique_code "
            + "(tenant_id, unique_value, barcode, seq_num, seq_len, activity_id, batch_id, status, "
            + "report_order_no, report_time, create_time) "
            + "values (?, ?, '690000000001', 1, 4, 900001, 900001, '1', 'SO-TEST-1', ?, ?)",
            TENANT_A, uniqueValue, LocalDateTime.now(), LocalDateTime.now());
    }

    private void postAddContactEvent(String state, String externalUserid, String welcomeCode) throws Exception {
        WXBizMsgCrypt crypt = new WXBizMsgCrypt(CALLBACK_TOKEN, CALLBACK_AES_KEY, CORP_ID);
        String timestamp = "1700000100";
        String nonce = "nonceClaimIntent";
        String eventXml = "<xml><ToUserName><![CDATA[" + CORP_ID + "]]></ToUserName>"
            + "<ChangeType><![CDATA[add_external_contact]]></ChangeType>"
            + "<ExternalUserID><![CDATA[" + externalUserid + "]]></ExternalUserID>"
            + "<State><![CDATA[" + state + "]]></State>"
            + "<WelcomeCode><![CDATA[" + welcomeCode + "]]></WelcomeCode></xml>";
        String postXml = crypt.encryptMsg(eventXml, timestamp, nonce);
        String signature = WXBizMsgCrypt.signature(CALLBACK_TOKEN, timestamp, nonce,
            WXBizMsgCrypt.extractEncrypt(postXml));
        MvcResult result = mockMvc.perform(post("/fawrs/qrcode/wework/callback")
                .param("tenantId", TENANT_A).param("msg_signature", signature)
                .param("timestamp", timestamp).param("nonce", nonce)
                .contentType(MediaType.TEXT_XML).content(postXml.getBytes(StandardCharsets.UTF_8)))
            .andReturn();
        assertEquals("success", result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private int bindCount(String externalUserid) {
        Integer count = jdbcTemplate.queryForObject("select count(*) from qrcode_wework_bind "
            + "where tenant_id = ? and code_id = (select id from qrcode_unique_code where unique_value = ?) "
            + "and external_userid = ?", Integer.class, TENANT_A, UNIQUE_VALUE, externalUserid);
        return count == null ? 0 : count;
    }

    private int allBindCount() {
        Integer count = jdbcTemplate.queryForObject("select count(*) from qrcode_wework_bind "
            + "where tenant_id = ? and code_id = (select id from qrcode_unique_code where unique_value = ?)",
            Integer.class, TENANT_A, UNIQUE_VALUE);
        return count == null ? 0 : count;
    }

    private String intentStatus() {
        return jdbcTemplate.queryForObject("select status from qrcode_add_intent "
            + "where tenant_id = ? and code_id = (select id from qrcode_unique_code where unique_value = ?) "
            + "order by id desc limit 1", String.class, TENANT_A, UNIQUE_VALUE);
    }

    private String codeStatus() {
        return jdbcTemplate.queryForObject("select status from qrcode_unique_code where unique_value = ?",
            String.class, UNIQUE_VALUE);
    }

    private String createIntentState() throws Exception {
        String sign = signService.sign(TENANT_A, UNIQUE_VALUE, 900001L);
        landingService.landing(UNIQUE_VALUE, sign, "127.0.0.1", "JUnit");
        List<String> requests = requestsTo("/cgi-bin/externalcontact/add_contact_way");
        assertEquals(1, requests.size(), requests.toString());
        return objectMapper.readTree(bodyOf(requests.get(0))).path("state").asText();
    }

    private int intentCount() {
        Integer count = jdbcTemplate.queryForObject(
            "select count(*) from qrcode_add_intent where tenant_id = ?", Integer.class, TENANT_A);
        return count == null ? 0 : count;
    }

    private List<String> requestsTo(String path) {
        return STUB_REQUESTS.stream().filter(request -> request.contains(path)).toList();
    }

    private String bodyOf(String request) {
        int separator = request.indexOf(' ');
        int bodyStart = request.indexOf(' ', separator + 1);
        return bodyStart < 0 ? "" : request.substring(bodyStart + 1);
    }

    private String extractTicketUrl(String welcomeBody) {
        int marker = welcomeBody.indexOf("/fawrs/qrcode/claim/ticket?token=");
        assertTrue(marker >= 0, welcomeBody);
        int end = marker;
        while (end < welcomeBody.length()) {
            char current = welcomeBody.charAt(end);
            if (current == '"' || current == '\\' || current == '\n' || current == ' ') {
                break;
            }
            end++;
        }
        return welcomeBody.substring(marker, end);
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, String body) throws IOException {
        String requestLine = exchange.getRequestMethod() + " " + exchange.getRequestURI()
            + " " + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        STUB_REQUESTS.add(requestLine);
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json;charset=UTF-8");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}
