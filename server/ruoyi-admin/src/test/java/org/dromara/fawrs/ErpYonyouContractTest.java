package org.dromara.fawrs;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.demoerp.DemoErpConfig;
import org.dromara.fawrs.erp.domain.ErpSyncLog;
import org.dromara.fawrs.erp.mapper.ErpSyncLogMapper;
import org.dromara.fawrs.erp.service.ErpConfigService;
import org.dromara.fawrs.erp.service.ErpGateway;
import org.dromara.fawrs.integration.erp.ErpClient;
import org.dromara.fawrs.integration.erp.ErpException;
import org.dromara.fawrs.integration.erp.YonyouErpClient;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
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

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * M8-8.4 用友（Yonyou）适配器契约测试：YonyouErpClient × demo-erp yonyou 报文形态 profile
 * 覆盖：token 换取/缓存/吊销后自动重取、三接口直连（40404 null/幂等/错凭证/故障注入）、
 * 租户配置 yonyou 后业务全链路（销售/退货回写）+ 门面解析
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class ErpYonyouContractTest {

    private static final String STORE_CLIENT_ID = "fawrsapp";
    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String TENANT = "100001";
    private static final String YY_APP_ID = "yonyou-demo";
    private static final String YY_APP_SECRET = "yonyou-secret-dev-only";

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
    private ErpGateway erpGateway;
    @Autowired
    private ErpSyncLogMapper erpSyncLogMapper;
    @Autowired
    private SaleOrderMapper saleOrderMapper;

    @BeforeAll
    static void startYonyouErp() {
        erpApp = new SpringApplicationBuilder(DemoErpConfig.class)
            .properties("server.port=0", "logging.level.root=WARN")
            .profiles("yonyou")
            .run();
        erpBaseUrl = "http://127.0.0.1:" + erpApp.getEnvironment().getProperty("local.server.port");
    }

    @AfterAll
    static void stopYonyouErp() {
        if (erpApp != null) {
            erpApp.close();
        }
    }

    private void configureYonyouErp() {
        erpConfigService.save(TENANT, "yonyou", erpBaseUrl, YY_APP_ID, YY_APP_SECRET, "0", "M8-8.4 契约测试");
        erpRest.postForEntity(erpBaseUrl + "/demo-erp/admin/reset", null, Map.class);
    }

    @Test
    @DisplayName("三接口直连契约：商品映射/未建档 null/销售幂等/退货单号/token 缓存与吊销自动重取/错凭证与故障注入")
    void clientContractDirect() {
        YonyouErpClient client = new YonyouErpClient(erpBaseUrl, YY_APP_ID, YY_APP_SECRET);
        erpRest.postForEntity(erpBaseUrl + "/demo-erp/admin/reset", null, Map.class);

        ErpClient.ErpProduct product = client.fetchProductByBarcode("ERP000000002");
        assertNotNull(product, "ERP000000002 应命中");
        assertEquals("ERP1002", product.productCode(), "code → productCode 映射异常");
        assertEquals("ERP-Demo卫衣", product.productName());
        assertEquals("灰色", product.colorName());
        assertEquals("L", product.sizeName());
        assertEquals(0, new BigDecimal("329.00").compareTo(product.retailPrice()), "retailPrice 数值异常："+product.retailPrice());

        assertNull(client.fetchProductByBarcode("YY-NOPE-000"), "40404 未建档应转 null");

        ErpClient.ErpSaleOrder sale = new ErpClient.ErpSaleOrder("YY-CT-001", "S001", LocalDate.of(2026, 10, 3),
            1, new BigDecimal("329.00"),
            List.of(new ErpClient.ErpSaleItem("ERP000000002", 1, new BigDecimal("329.00"), new BigDecimal("329.00"))));
        String erpBillNo = client.pushSaleOrder(sale);
        assertEquals("YY-S-YY-CT-001", erpBillNo);
        assertEquals(erpBillNo, client.pushSaleOrder(sale), "同 billNo 重推应幂等返回原单号");

        ErpClient.ErpReturnOrder ret = new ErpClient.ErpReturnOrder("YY-CT-R-001", "YY-CT-001", "partial", "尺码不合适",
            List.of(new ErpClient.ErpSaleItem("ERP000000002", 1, new BigDecimal("329.00"), new BigDecimal("329.00"))));
        assertEquals("YY-R-YY-CT-R-001", client.pushReturnOrder(ret));

        JsonNode state = erpRest.getForObject(erpBaseUrl + "/demo-erp/admin/state", JsonNode.class);
        assertEquals(1, state.at("/data/yonyouTokenIssues").asInt(), "多次调用应复用缓存 token 只签发一次：" + state);

        erpRest.postForEntity(erpBaseUrl + "/demo-erp/admin/revoke-auth?type=yonyou", null, Map.class);
        assertNotNull(client.fetchProductByBarcode("ERP000000002"), "吊销后应自动重取 token 成功");
        state = erpRest.getForObject(erpBaseUrl + "/demo-erp/admin/state", JsonNode.class);
        assertEquals(2, state.at("/data/yonyouTokenIssues").asInt(), "吊销后应重新签发：" + state);

        YonyouErpClient wrongSecret = new YonyouErpClient(erpBaseUrl, YY_APP_ID, "wrong-secret");
        ErpException authEx = assertThrows(ErpException.class, () -> wrongSecret.fetchProductByBarcode("ERP000000002"));
        assertTrue(authEx.getMessage().contains("40100"), "错凭证应 token 换取失败：" + authEx.getMessage());

        erpRest.postForEntity(erpBaseUrl + "/demo-erp/admin/fault?type=product&count=1", null, Map.class);
        ErpException faultEx = assertThrows(ErpException.class, () -> client.fetchProductByBarcode("ERP000000002"));
        assertTrue(faultEx.getMessage().contains("50000"), "故障注入应失败：" + faultEx.getMessage());
    }

    @Test
    @DisplayName("门面解析：租户配 yonyou → YonyouErpClient；缺参校验拒绝；停用返回 null")
    void gatewayResolvesYonyou() {
        configureYonyouErp();
        assertInstanceOf(YonyouErpClient.class, erpGateway.clientFor(TENANT), "yonyou 类型应解析为 YonyouErpClient");

        assertThrows(ServiceException.class,
            () -> erpConfigService.save(TENANT, "yonyou", "", YY_APP_ID, YY_APP_SECRET, "0", "缺地址"));
        assertThrows(ServiceException.class,
            () -> erpConfigService.save("109998", "yonyou", erpBaseUrl, YY_APP_ID, "", "0", "缺密钥"));

        erpConfigService.save(TENANT, "yonyou", erpBaseUrl, YY_APP_ID, YY_APP_SECRET, "1", "停用");
        assertNull(erpGateway.clientFor(TENANT), "停用应返回 null");
        erpConfigService.save(TENANT, "yonyou", erpBaseUrl, YY_APP_ID, YY_APP_SECRET, "0", "恢复启用");
    }

    @Test
    @DisplayName("销售单推送：yonyou 适配器推 demo-erp(yonyou) 成功回写 erp_doc_no")
    void salePushSuccess() throws Exception {
        configureYonyouErp();
        String token = storeLogin("S001", null);
        JsonNode resp = submit(token, "req-yy-001", "[{\"barcode\":\"690000000001\",\"qty\":2}]");
        assertEquals(200, resp.get("code").asInt(), "报单失败：" + resp);
        long orderId = resp.at("/data/orderId").asLong();

        ErpSyncLog syncLog = waitFor(() -> latestLog("sale", orderId),
            log -> "success".equals(log.getStatus()) || "error".equals(log.getStatus()));
        assertEquals("success", syncLog.getStatus(), "推送失败：" + syncLog.getErrorMsg());
        assertTrue(syncLog.getErpDocNo().startsWith("YY-S-"), "ERP 单号回写异常：" + syncLog.getErpDocNo());

        org.dromara.fawrs.sales.domain.SaleOrder order = TenantHelper.ignore(() -> saleOrderMapper.selectById(orderId));
        assertEquals("success", order.getErpSyncStatus());

        JsonNode state = erpRest.getForObject(erpBaseUrl + "/demo-erp/admin/state", JsonNode.class);
        assertEquals(1, state.at("/data/saleOrders").size(), "demo-erp(yonyou) 未收到销售单：" + state);
        assertEquals(resp.at("/data/orderNo").asText(), state.at("/data/saleOrders/0/order_no").asText());
        assertTrue(state.at("/data/saleOrders/0/items").asText().contains("barcode"), "应按用友 details 报文留痕：" + state);
    }

    @Test
    @DisplayName("故障注入：用友挂掉不阻塞报单；手动重推成功")
    void faultInjectionThenRePush() throws Exception {
        configureYonyouErp();
        erpRest.postForEntity(erpBaseUrl + "/demo-erp/admin/fault?type=sale&count=1", null, Map.class);

        String token = storeLogin("S001", null);
        JsonNode resp = submit(token, "req-yy-002", "[{\"barcode\":\"690000000001\",\"qty\":1}]");
        assertEquals(200, resp.get("code").asInt(), "ERP 故障不应阻塞报单：" + resp);
        long orderId = resp.at("/data/orderId").asLong();

        ErpSyncLog syncLog = waitFor(() -> latestLog("sale", orderId),
            log -> "error".equals(log.getStatus()) || "success".equals(log.getStatus()) && log.getRetryCount() > 1);
        assertEquals("error", syncLog.getStatus(), "故障注入下应推送失败：" + syncLog.getStatus());
        assertTrue(syncLog.getErrorMsg().contains("50000"), "失败原因留痕异常：" + syncLog.getErrorMsg());

        String adminToken = adminLogin(TENANT, "csa", "123456");
        mockMvc.perform(post("/fawrs/erp/sync/re-push/" + syncLog.getId()).headers(adminAuth(adminToken)))
            .andExpect(status().isOk());
        ErpSyncLog retried = waitFor(() -> latestLog("sale", orderId),
            log -> "success".equals(log.getStatus()) || "error".equals(log.getStatus()) && log.getRetryCount() >= 2);
        assertEquals("success", retried.getStatus(), "重推应成功：" + retried.getErrorMsg());
        assertEquals(2, retried.getRetryCount());
    }

    @Test
    @DisplayName("退货单推送：成功回写 YY-R- 单号")
    void returnPushSuccess() throws Exception {
        configureYonyouErp();
        String token = storeLogin("S001", null);
        JsonNode sale = submit(token, "req-yy-003", "[{\"barcode\":\"690000000001\",\"qty\":2}]");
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
                .content(("{\"requestId\":\"ret-yy-003\",\"orderId\":" + orderId + ",\"type\":\"partial\","
                    + "\"reason\":\"尺码不合适\",\"items\":[{\"orderItemId\":" + itemId + ",\"qty\":1}]}")
                    .getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, returnResp.get("code").asInt(), "退货失败：" + returnResp);
        long returnId = returnResp.at("/data/returnId").asLong();

        ErpSyncLog returnLog = waitFor(() -> latestLog("return", returnId),
            log -> "success".equals(log.getStatus()) || "error".equals(log.getStatus()));
        assertEquals("success", returnLog.getStatus(), "退货推送失败：" + returnLog.getErrorMsg());
        assertTrue(returnLog.getErpDocNo().startsWith("YY-R-"), "ERP 退货单号回写异常：" + returnLog.getErpDocNo());

        JsonNode state = erpRest.getForObject(erpBaseUrl + "/demo-erp/admin/state", JsonNode.class);
        assertEquals(1, state.at("/data/returnOrders").size(), "demo-erp(yonyou) 未收到退货单：" + state);
        assertEquals("partial", state.at("/data/returnOrders/0/type").asText());
    }

    @Test
    @DisplayName("OCR 未知条码 ERP 优先：用友命中自动建档（productSource=erp）")
    void unknownBarcodeErpFirst() throws Exception {
        configureYonyouErp();
        String token = storeLogin("S001", null);
        JsonNode resp = submit(token, "req-yy-004", "[{\"barcode\":\"ERP000000003\",\"qty\":1}]");
        assertEquals(200, resp.get("code").asInt(), "ERP 命中应报单成功：" + resp);
        long orderId = resp.at("/data/orderId").asLong();

        JsonNode detail = objectMapper.readTree(mockMvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/store-api/sale/" + orderId)
                    .headers(storeAuth(token)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals("ERP1003", detail.at("/data/items/0/productCode").asText(), "应按 ERP 资料建档：" + detail);

        ErpSyncLog syncLog = waitFor(() -> latestLog("sale", orderId),
            log -> "success".equals(log.getStatus()) || "error".equals(log.getStatus()));
        assertEquals("success", syncLog.getStatus());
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
