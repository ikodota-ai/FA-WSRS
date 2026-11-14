package org.dromara.fawrs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 批发商大屏 + 销售报表集成测试：真实造单（含退货）后校验聚合口径（净件数 = 销售 - 已退，作废除外）
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class ScreenReportIntegrationTest {

    private static final String CLIENT_ID = "fawrsapp";
    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    private HttpHeaders storeAuth(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("Authorization", "Bearer " + token);
        headers.add("clientid", CLIENT_ID);
        return headers;
    }

    private HttpHeaders adminAuth(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("Authorization", "Bearer " + token);
        headers.add("clientid", ADMIN_CLIENT_ID);
        return headers;
    }

    private String storeLogin() throws Exception {
        MvcResult result = mockMvc.perform(post("/store-api/auth/login")
                .header("clientid", CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identity\":\"store\",\"code\":\"S001\",\"password\":\"123456\"}"))
            .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
            .at("/data/access_token").asText();
    }

    private String adminLogin() throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                .header("clientid", ADMIN_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"tenantId\":\"100001\",\"username\":\"csa\",\"password\":\"123456\","
                    + "\"clientId\":\"" + ADMIN_CLIENT_ID + "\",\"grantType\":\"password\"}"))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, root.at("/code").asInt(), "管理员登录失败：" + root);
        return root.at("/data/access_token").asText();
    }

    private long submitOrder(String token, String requestId, int qty) throws Exception {
        MvcResult result = mockMvc.perform(post("/store-api/sale/submit")
                .headers(storeAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"requestId\":\"" + requestId + "\",\"source\":\"scan\","
                    + "\"items\":[{\"barcode\":\"690000000001\",\"qty\":" + qty + "}]}"))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, root.at("/code").asInt(), "报销售失败：" + root);
        return root.at("/data/orderId").asLong();
    }

    private JsonNode adminGet(String token, String url) throws Exception {
        MvcResult result = mockMvc.perform(get(url).headers(adminAuth(token)))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, root.at("/code").asInt(), url + " 调用失败：" + root);
        return root.at("/data");
    }

    /**
     * 造数：2 单（2件 + 3件）→ 第1单退 1 件 → 净件数 = 4
     */
    private String prepareData() throws Exception {
        String storeToken = storeLogin();
        long orderId = submitOrder(storeToken, "req-scr-001", 2);
        submitOrder(storeToken, "req-scr-002", 3);
        mockMvc.perform(post("/store-api/sale/return")
                .headers(storeAuth(storeToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"requestId\":\"req-scr-ret1\",\"orderId\":" + orderId + ",\"type\":\"partial\","
                    + "\"reason\":\"测试\",\"items\":[{\"orderItemId\":" + firstItemId(storeToken, orderId) + ",\"qty\":1}]}"))
            .andExpect(status().isOk());
        return adminLogin();
    }

    private long firstItemId(String token, long orderId) throws Exception {
        MvcResult result = mockMvc.perform(get("/store-api/sale/" + orderId).headers(storeAuth(token)))
            .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
            .at("/data/items/0/id").asLong();
    }

    @Test
    @DisplayName("大屏聚合：净件数口径 / 门店TOP / 最近流水 / 省级分布")
    void screenStats() throws Exception {
        String token = prepareData();
        JsonNode data = adminGet(token, "/fawrs/screen/stats");
        assertEquals(4, data.at("/today/netQty").asInt(), "今日净件数");
        assertEquals(2, data.at("/today/orderCount").asInt(), "今日单数");
        assertEquals("995.00", data.at("/today/totalAmount").asText(), "今日金额");
        assertTrue(data.at("/storeTop/0/storeName").asText().contains("测试门店A1"), "门店TOP");
        assertEquals(4, data.at("/storeTop/0/netQty").asInt(), "门店TOP净件数");
        assertTrue(data.at("/recentOrders").size() >= 2, "最近流水");
        assertTrue(data.at("/productTop/0/productName").asText().contains("测试运动鞋"), "商品TOP");
        assertTrue(data.at("/provinceAgg").size() >= 1, "省级分布");
    }

    @Test
    @DisplayName("报表：趋势补零 / 三维度排行 / 占比")
    void reportApis() throws Exception {
        String token = prepareData();
        String today = LocalDate.now().toString();

        JsonNode trend = adminGet(token, "/fawrs/report/trend");
        assertEquals(7, trend.size(), "默认近7天补零");
        JsonNode todayRow = null;
        for (JsonNode row : trend) {
            if (today.equals(row.at("/bizDate").asText())) {
                todayRow = row;
            }
        }
        assertTrue(todayRow != null, "趋势含今日");
        assertEquals(4, todayRow.at("/netQty").asInt(), "今日趋势净件数");

        JsonNode storeRank = adminGet(token, "/fawrs/report/rank?dimension=store");
        assertTrue(storeRank.at("/0/name").asText().contains("测试门店A1"), "门店排行");
        assertEquals("100.00", storeRank.at("/0/percent").asText(), "单门店占比100%");

        JsonNode productRank = adminGet(token, "/fawrs/report/rank?dimension=product");
        assertEquals(4, productRank.at("/0/netQty").asInt(), "商品排行净件数");

        JsonNode spRank = adminGet(token, "/fawrs/report/rank?dimension=salesperson");
        assertTrue(spRank.at("/0/name").asText().contains("王小花"), "营业员排行（默认店员带出）");

        JsonNode share = adminGet(token, "/fawrs/report/share?dimension=store");
        assertTrue(share.size() >= 1 && share.size() <= 6, "占比TOP+其他");
    }

    @Test
    @DisplayName("销售单导出：FastExcel 字节流")
    void exportOrders() throws Exception {
        String token = prepareData();
        MvcResult result = mockMvc.perform(post("/fawrs/report/export")
                .headers(adminAuth(token)))
            .andExpect(status().isOk()).andReturn();
        byte[] bytes = result.getResponse().getContentAsByteArray();
        assertTrue(bytes.length > 500, "导出内容非空");
        String contentType = String.valueOf(result.getResponse().getContentType());
        assertTrue(contentType.contains("spreadsheet") || contentType.contains("octet-stream"), "导出类型：" + contentType);
    }
}
