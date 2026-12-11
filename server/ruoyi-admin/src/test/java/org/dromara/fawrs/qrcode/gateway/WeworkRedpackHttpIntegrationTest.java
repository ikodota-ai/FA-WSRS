package org.dromara.fawrs.qrcode.gateway;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("dev")
class WeworkRedpackHttpIntegrationTest {

    private static final String TENANT = "100001";
    private static final String CORP_ID = "ww-corp-001";
    private static final String MCH_ID = "1600000001";
    private static final String AGENT_ID = "1000002";
    private static final String API_V2_KEY = "api-v2-secret";
    private static final String PAY_SECRET = "pay-application-secret";
    private static final String BILL_NO = MCH_ID + "202612060000000001";
    private static final String OPENID = "oTestOpenid0001";

    private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();
    private HttpServer server;
    private WeworkRedpackGateway gateway;
    private volatile int sendHttpStatus = 200;
    private volatile String sendResponse = successResponse();
    private volatile int queryHttpStatus = 200;
    private volatile String queryResponse = queryReceivedResponse();

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/mmpaymkttransfers/sendworkwxredpack", exchange -> handle(exchange, true));
        server.createContext("/mmpaymkttransfers/queryworkwxredpack", exchange -> handle(exchange, false));
        server.start();

        TenantWeworkConfig config = new TenantWeworkConfig();
        config.setTenantId(TENANT);
        config.setProvider(TenantWeworkConfig.PROVIDER_WEWORK);
        config.setCorpId(CORP_ID);
        config.setMchId(MCH_ID);
        config.setPayAgentId(AGENT_ID);

        TenantWeworkConfigService configService = mock(TenantWeworkConfigService.class);
        when(configService.getByTenant(TENANT)).thenReturn(config);
        when(configService.apiV2KeyOf(config)).thenReturn(API_V2_KEY);
        when(configService.paySecretOf(config)).thenReturn(PAY_SECRET);

        IntegrationProperties properties = new IntegrationProperties();
        properties.getQrcode().setPayApiBase("http://127.0.0.1:" + server.getAddress().getPort());
        gateway = new WeworkRedpackGateway(configService, properties,
            new WeworkPaySigner(), new WeworkMerchantTls());
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void sendAndQueryUseOfficialPathsSameBillNoAndValidSignatures() {
        RedpackCommand command = command();

        RedpackResult sent = gateway.send(command);
        RedpackResult queried = gateway.query(command);

        assertEquals(RedpackStatus.SUCCESS, sent.status());
        assertEquals("WX-SEND-LIST-001", sent.channelOrderNo());
        assertEquals(RedpackStatus.SUCCESS, queried.status());
        assertEquals("WX-DETAIL-001", queried.channelOrderNo());
        assertEquals(2, requests.size());
        assertEquals("/mmpaymkttransfers/sendworkwxredpack", requests.get(0).path());
        assertEquals("/mmpaymkttransfers/queryworkwxredpack", requests.get(1).path());

        Map<String, String> sendFields = xmlFields(requests.get(0).body());
        Map<String, String> queryFields = xmlFields(requests.get(1).body());
        assertEquals(BILL_NO, sendFields.get("mch_billno"));
        assertEquals(BILL_NO, queryFields.get("mch_billno"));
        assertEquals(CORP_ID, sendFields.get("wxappid"));
        assertEquals(CORP_ID, queryFields.get("appid"));
        assertEquals(AGENT_ID, sendFields.get("agentid"));
        assertEquals(OPENID, sendFields.get("re_openid"));
        assertEquals("100", sendFields.get("total_amount"));

        WeworkPaySigner signer = new WeworkPaySigner();
        assertEquals(sendFields.get("sign"), signer.signPay(sendFields, API_V2_KEY));
        Map<String, String> workFields = new HashMap<>();
        for (String field : List.of("act_name", "mch_billno", "mch_id", "nonce_str",
            "re_openid", "total_amount", "wxappid")) {
            workFields.put(field, sendFields.get(field));
        }
        assertEquals(sendFields.get("workwx_sign"), signer.signWorkWx(workFields, PAY_SECRET));
        assertFalse(requests.get(0).body().contains(API_V2_KEY));
        assertFalse(requests.get(0).body().contains(PAY_SECRET));
        assertFalse(requests.get(1).body().contains(API_V2_KEY));
    }

    @Test
    void businessFailureIsFailedWhileMalformedEmptyAndHttp500AreUnknown() {
        sendResponse = "<xml><return_code>SUCCESS</return_code><result_code>FAIL</result_code>"
            + "<err_code>NOTENOUGH</err_code><err_code_des>余额不足</err_code_des></xml>";
        RedpackResult insufficient = gateway.send(command());
        assertEquals(RedpackStatus.FAILED, insufficient.status());
        assertEquals("NOTENOUGH", insufficient.failCode());

        sendResponse = "<xml><return_code>SUCCESS";
        assertEquals(RedpackStatus.UNKNOWN, gateway.send(command()).status());

        sendResponse = "";
        assertEquals(RedpackStatus.UNKNOWN, gateway.send(command()).status());

        sendHttpStatus = 500;
        sendResponse = "server error";
        assertEquals(RedpackStatus.UNKNOWN, gateway.send(command()).status());
    }

    @Test
    void queryProcessingRemainsUnknownAndQueryFailureIsFailed() {
        queryResponse = "<xml><return_code>SUCCESS</return_code><result_code>SUCCESS</result_code>"
            + "<mch_billno>" + BILL_NO + "</mch_billno><status>SENDING</status></xml>";
        assertEquals(RedpackStatus.UNKNOWN, gateway.query(command()).status());

        queryResponse = "<xml><return_code>SUCCESS</return_code><result_code>SUCCESS</result_code>"
            + "<mch_billno>" + BILL_NO + "</mch_billno><status>FAILED</status>"
            + "<reason>openid mismatch</reason></xml>";
        RedpackResult failed = gateway.query(command());
        assertEquals(RedpackStatus.FAILED, failed.status());
        assertTrue(failed.failReason().contains("openid mismatch"));
    }

    private void handle(HttpExchange exchange, boolean send) throws IOException {
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        requests.add(new RecordedRequest(exchange.getRequestURI().getPath(), body));
        int status = send ? sendHttpStatus : queryHttpStatus;
        String response = send ? sendResponse : queryResponse;
        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "text/xml; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            exchange.getResponseBody().write(bytes);
        }
        exchange.close();
    }

    private RedpackCommand command() {
        return new RedpackCommand(TENANT, "wm-external-001", OPENID,
            BILL_NO, 100, "扫码溯源领奖活动");
    }

    private static String successResponse() {
        return "<xml><return_code><![CDATA[SUCCESS]]></return_code>"
            + "<result_code><![CDATA[SUCCESS]]></result_code>"
            + "<mch_billno><![CDATA[" + BILL_NO + "]]></mch_billno>"
            + "<send_listid><![CDATA[WX-SEND-LIST-001]]></send_listid></xml>";
    }

    private static String queryReceivedResponse() {
        return "<xml><return_code>SUCCESS</return_code><result_code>SUCCESS</result_code>"
            + "<mch_billno>" + BILL_NO + "</mch_billno>"
            + "<detail_id>WX-DETAIL-001</detail_id><status>RECEIVED</status></xml>";
    }

    private static Map<String, String> xmlFields(String xml) {
        Map<String, String> fields = new HashMap<>();
        Matcher matcher = Pattern.compile("<(?!xml>)([A-Za-z0-9_]+)>(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?</\\1>",
            Pattern.DOTALL).matcher(xml);
        while (matcher.find()) {
            fields.put(matcher.group(1), matcher.group(2));
        }
        return fields;
    }

    private record RecordedRequest(String path, String body) {
    }
}
