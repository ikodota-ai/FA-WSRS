package org.dromara.fawrs;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.demoerp.DemoErpConfig;
import org.dromara.fawrs.erp.domain.ErpSyncLog;
import org.dromara.fawrs.erp.mapper.ErpSyncLogMapper;
import org.dromara.fawrs.erp.service.ErpConfigService;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleReturnOrder;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnOrderMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * M4 ERP 网关集成测试：通用 HTTP JSON 适配器 × Demo ERP 模拟服务端（真实 HTTP + 签名互验）
 * 覆盖：销售单推送成功回写 / 故障注入不阻塞业务+手动重推 / 退货单推送 / OCR 未知条码 ERP 优先建档
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class ErpHttpIntegrationTest {

    private static final String STORE_CLIENT_ID = "fawrsapp";
    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String TENANT = "100001";

    private static ConfigurableApplicationContext erpApp;
    private static String erpBaseUrl;
    private final TestRestTemplate erpRest = new TestRestTemplate();

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private ErpConfigService erpConfigService;
    @Autowired
    private ErpSyncLogMapper erpSyncLogMapper;
    @Autowired
    private SaleOrderMapper saleOrderMapper;
    @Autowired
    private SaleReturnOrderMapper saleReturnOrderMapper;

    @BeforeAll
    static void startDemoErp() {
        erpApp = new SpringApplicationBuilder(DemoErpConfig.class)
            .properties("server.port=0", "logging.level.root=WARN")
            .run();
        erpBaseUrl = "http://127.0.0.1:" + erpApp.getEnvironment().getProperty("local.server.port");
    }

    @AfterAll
    static void stopDemoErp() {
        if (erpApp != null) {
            erpApp.close();
        }
    }

    private void configureHttpErp() {
        erpConfigService.save(TENANT, "http", erpBaseUrl, "fawrs-demo", "demo-secret-dev-only", "0", "集成测试");
        erpRest.postForEntity(erpBaseUrl + "/demo-erp/admin/reset", null, Map.class);
    }

    @Test
    @DisplayName("销售单推送：HTTP 适配器推 demo-erp 成功回写 erp_doc_no")
    void salePushSuccess() throws Exception {
        configureHttpErp();
        String token = storeLogin("S001", null);
        JsonNode resp = submit(token, "req-erp-001", "[{\"barcode\":\"690000000001\",\"qty\":2}]");
        assertEquals(200, resp.get("code").asInt(), "报单失败：" + resp);
        long orderId = resp.at("/data/orderId").asLong();

        ErpSyncLog syncLog = waitFor(() -> latestLog("sale", orderId),
            log -> "success".equals(log.getStatus()) || "error".equals(log.getStatus()));
        assertEquals("success", syncLog.getStatus(), "推送失败：" + syncLog.getErrorMsg());
        assertTrue(syncLog.getErpDocNo().startsWith("DEMO-ERP-"), "ERP 单号回写异常：" + syncLog.getErpDocNo());
        assertNotNull(syncLog.getRequestPayload());
        assertTrue(syncLog.getRequestPayload().contains("690000000001"));

        SaleOrder order = TenantHelper.ignore(() -> saleOrderMapper.selectById(orderId));
        assertEquals("success", order.getErpSyncStatus());

        JsonNode state = erpRest.getForObject(erpBaseUrl + "/demo-erp/admin/state", JsonNode.class);
        assertEquals(1, state.at("/data/saleOrders").size(), "demo-erp 未收到销售单：" + state);
        assertEquals(resp.at("/data/orderNo").asText(), state.at("/data/saleOrders/0/order_no").asText());
    }

    @Test
    @DisplayName("故障注入：ERP 挂掉不阻塞报单；手动重推成功")
    void faultInjectionThenRePush() throws Exception {
        configureHttpErp();
        erpRest.postForEntity(erpBaseUrl + "/demo-erp/admin/fault?type=sale&count=1", null, Map.class);

        String token = storeLogin("S001", null);
        JsonNode resp = submit(token, "req-erp-002", "[{\"barcode\":\"690000000001\",\"qty\":1}]");
        assertEquals(200, resp.get("code").asInt(), "ERP 故障不应阻塞报单：" + resp);
        assertEquals("submitted", resp.at("/data/status").asText());
        long orderId = resp.at("/data/orderId").asLong();

        ErpSyncLog syncLog = waitFor(() -> latestLog("sale", orderId),
            log -> "error".equals(log.getStatus()) || "success".equals(log.getStatus()) && log.getRetryCount() > 1);
        assertEquals("error", syncLog.getStatus(), "故障注入下应推送失败：" + syncLog.getStatus());
        assertTrue(syncLog.getErrorMsg().contains("故障注入"), "失败原因留痕异常：" + syncLog.getErrorMsg());

        String adminToken = adminLogin(TENANT, "csa", "123456");
        mockMvc.perform(post("/fawrs/erp/sync/re-push/" + syncLog.getId()).headers(adminAuth(adminToken)))
            .andExpect(status().isOk());
        ErpSyncLog retried = waitFor(() -> latestLog("sale", orderId),
            log -> "success".equals(log.getStatus()) || "error".equals(log.getStatus()) && log.getRetryCount() >= 2);
        assertEquals("success", retried.getStatus(), "重推应成功：" + retried.getErrorMsg());
        assertEquals(2, retried.getRetryCount());
    }

    @Test
    @DisplayName("退货单推送：成功回写 erp_return_no")
    void returnPushSuccess() throws Exception {
        configureHttpErp();
        String token = storeLogin("S001", null);
        JsonNode sale = submit(token, "req-erp-003", "[{\"barcode\":\"690000000001\",\"qty\":2}]");
        long orderId = sale.at("/data/orderId").asLong();
        waitFor(() -> latestLog("sale", orderId), log -> "success".equals(log.getStatus()));

        JsonNode detail = objectMapper.readTree(mockMvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/store-api/sale/" + orderId)
                    .headers(storeAuth(token)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        long itemId = detail.at("/data/items/0/id").asLong();
        JsonNode returnResp = objectMapper.readTree(mockMvc.perform(post("/store-api/sale/return")
                .headers(storeAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"requestId\":\"ret-erp-003\",\"orderId\":" + orderId + ",\"type\":\"partial\","
                    + "\"reason\":\"尺码不合适\",\"items\":[{\"orderItemId\":" + itemId + ",\"qty\":1}]}")
                    .getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, returnResp.get("code").asInt(), "退货失败：" + returnResp);
        long returnId = returnResp.at("/data/returnId").asLong();

        ErpSyncLog returnLog = waitFor(() -> latestLog("return", returnId),
            log -> "success".equals(log.getStatus()) || "error".equals(log.getStatus()));
        assertEquals("success", returnLog.getStatus(), "退货推送失败：" + returnLog.getErrorMsg());
        assertTrue(returnLog.getErpDocNo().startsWith("DEMO-ERP-R-"), "ERP 退货单号回写异常：" + returnLog.getErpDocNo());

        JsonNode state = erpRest.getForObject(erpBaseUrl + "/demo-erp/admin/state", JsonNode.class);
        assertEquals(1, state.at("/data/returnOrders").size(), "demo-erp 未收到退货单：" + state);
        assertEquals("partial", state.at("/data/returnOrders/0/type").asText());
    }

    @Test
    @DisplayName("OCR 未知条码 ERP 优先：ERP 命中自动建档（productSource=erp）")
    void unknownBarcodeErpFirst() throws Exception {
        configureHttpErp();
        String token = storeLogin("S001", null);
        JsonNode resp = submit(token, "req-erp-004", "[{\"barcode\":\"ERP000000003\",\"qty\":1}]");
        assertEquals(200, resp.get("code").asInt(), "ERP 命中应报单成功：" + resp);
        long orderId = resp.at("/data/orderId").asLong();

        JsonNode detail = objectMapper.readTree(mockMvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/store-api/sale/" + orderId)
                    .headers(storeAuth(token)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals("ERP1003", detail.at("/data/items/0/productCode").asText(), "应按 ERP 资料建档：" + detail);
        assertEquals("ERP-Demo休闲裤", detail.at("/data/items/0/productName").asText());

        ErpSyncLog syncLog = waitFor(() -> latestLog("sale", orderId),
            log -> "success".equals(log.getStatus()) || "error".equals(log.getStatus()));
        assertEquals("success", syncLog.getStatus());
    }

    @Test
    @DisplayName("ERP 配置接口：保存/脱敏查询/测试查询/同步日志分页/文档下载")
    void erpConfigApis() throws Exception {
        String adminToken = adminLogin(TENANT, "csa", "123456");
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/fawrs/erp/config")
                .headers(adminAuth(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"erpType\":\"http\",\"baseUrl\":\"" + erpBaseUrl + "\",\"appKey\":\"fawrs-demo\","
                    + "\"appSecret\":\"demo-secret-dev-only\",\"status\":\"0\"}").getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk());

        JsonNode config = objectMapper.readTree(mockMvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/fawrs/erp/config")
                    .headers(adminAuth(adminToken)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(erpBaseUrl, config.at("/data/baseUrl").asText());
        assertTrue(config.at("/data/appSecretSet").asBoolean(), "AppSecret 应脱敏为已设置标记");
        assertEquals(-1, config.toString().indexOf("demo-secret-dev-only"), "接口不得泄露 AppSecret 明文");

        JsonNode testResp = objectMapper.readTree(mockMvc.perform(post("/fawrs/erp/test")
                .headers(adminAuth(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"barcode\":\"ERP000000001\"}".getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertTrue(testResp.at("/data/found").asBoolean(), "测试查询应命中：" + testResp);

        MvcResult doc = mockMvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/fawrs/erp/doc")
                    .headers(adminAuth(adminToken)))
            .andExpect(status().isOk()).andReturn();
        assertTrue(doc.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("HMAC-SHA256"));
    }

    private ErpSyncLog latestLog(String docType, Long docId) {
        List<ErpSyncLog> logs = TenantHelper.ignore(() ->
            erpSyncLogMapper.selectList(new LambdaQueryWrapper<ErpSyncLog>()
                .eq(ErpSyncLog::getDocType, docType)
                .eq(ErpSyncLog::getDocId, docId)
                .orderByDesc(ErpSyncLog::getId).last("limit 1")));
        return logs.isEmpty() ? null : logs.get(0);
    }

    private ErpSyncLog waitFor(Supplier<ErpSyncLog> supplier,
                               java.util.function.Predicate<ErpSyncLog> done) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 15_000;
        ErpSyncLog log = null;
        while (System.currentTimeMillis() < deadline) {
            log = supplier.get();
            if (log != null && done.test(log)) {
                return log;
            }
            Thread.sleep(200);
        }
        return log;
    }

    private String storeLogin(String code, String staffName) throws Exception {
        StringBuilder body = new StringBuilder("{\"identity\":\"store\",\"code\":\"" + code + "\",\"password\":\"123456\"");
        if (staffName != null) {
            body.append(",\"staffName\":\"").append(staffName).append("\"");
        }
        body.append("}");
        MvcResult result = mockMvc.perform(post("/store-api/auth/login")
                .header("clientid", STORE_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.toString().getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, root.get("code").asInt(), "门店登录失败：" + root);
        return root.at("/data/access_token").asText();
    }

    private JsonNode submit(String token, String requestId, String itemsJson) throws Exception {
        MvcResult result = mockMvc.perform(post("/store-api/sale/submit")
                .headers(storeAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"requestId\":\"" + requestId + "\",\"items\":" + itemsJson + "}")
                    .getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String adminLogin(String tenantId, String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                .header("clientid", ADMIN_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"tenantId\":\"" + tenantId + "\",\"username\":\"" + username + "\",\"password\":\""
                    + password + "\",\"clientId\":\"" + ADMIN_CLIENT_ID + "\",\"grantType\":\"password\"}")
                    .getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, root.get("code").asInt(), "后台登录失败：" + root);
        return root.at("/data/access_token").asText();
    }

    private HttpHeaders storeAuth(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("clientid", STORE_CLIENT_ID);
        headers.add("Authorization", "Bearer " + token);
        return headers;
    }

    private HttpHeaders adminAuth(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("clientid", ADMIN_CLIENT_ID);
        headers.add("Authorization", "Bearer " + token);
        return headers;
    }
}
