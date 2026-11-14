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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 退货/作废集成测试：部分退（可退数量校验）→ 再退 → 超退拦截 → 整单作废 → 数据回落 → ERP 异步推送
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class SaleReturnIntegrationTest {

    private static final String CLIENT_ID = "fawrsapp";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    private String login(String identity, String staffName) throws Exception {
        String code = "merchant".equals(identity) ? "M001" : "S001";
        StringBuilder body = new StringBuilder("{\"identity\":\"" + identity + "\",\"code\":\"" + code + "\",\"password\":\"123456\"");
        if (staffName != null) {
            body.append(",\"staffName\":\"").append(staffName).append("\"");
        }
        body.append("}");
        MvcResult result = mockMvc.perform(post("/store-api/auth/login")
                .header("clientid", CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.toString().getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode root = readJson(result);
        assertEquals(200, root.get("code").asInt(), "登录失败：" + root);
        return root.at("/data/access_token").asText();
    }

    private HttpHeaders auth(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("clientid", CLIENT_ID);
        headers.add("Authorization", "Bearer " + token);
        return headers;
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private long submitOrder(String token, String requestId, String itemsJson) throws Exception {
        String body = "{\"requestId\":\"" + requestId + "\",\"items\":" + itemsJson + "}";
        MvcResult result = mockMvc.perform(post("/store-api/sale/submit")
                .headers(auth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode resp = readJson(result);
        assertEquals(200, resp.get("code").asInt(), "提交失败：" + resp);
        return resp.at("/data/orderId").asLong();
    }

    private JsonNode submitReturn(String token, String requestId, long orderId, String type, String itemsJson) throws Exception {
        StringBuilder body = new StringBuilder("{\"requestId\":\"" + requestId + "\",\"orderId\":" + orderId
            + ",\"type\":\"" + type + "\",\"reason\":\"尺码不合适\"");
        if (itemsJson != null) {
            body.append(",\"items\":").append(itemsJson);
        }
        body.append("}");
        MvcResult result = mockMvc.perform(post("/store-api/sale/return")
                .headers(auth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.toString().getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk())
            .andReturn();
        return readJson(result);
    }

    private JsonNode detail(String token, long orderId) throws Exception {
        MvcResult result = mockMvc.perform(get("/store-api/sale/" + orderId).headers(auth(token)))
            .andExpect(status().isOk())
            .andReturn();
        return readJson(result);
    }

    @Test
    @DisplayName("部分退→再退→超退拦截→整单作废：状态机与数据回落正确")
    void partialThenVoidFlow() throws Exception {
        String token = login("store", null);
        long orderId = submitOrder(token, "req-ret-001",
            "[{\"barcode\":\"690000000001\",\"qty\":3},{\"barcode\":\"690000000002\",\"qty\":2}]");
        JsonNode detail = detail(token, orderId);
        long item1 = detail.at("/data/items/0/id").asLong();
        long item2 = detail.at("/data/items/1/id").asLong();

        // ① 部分退：item1 退 1 件
        JsonNode ret1 = submitReturn(token, "req-ret-r1", orderId, "partial",
            "[{\"orderItemId\":" + item1 + ",\"qty\":1}]");
        assertEquals(200, ret1.get("code").asInt(), "部分退失败：" + ret1);
        assertEquals(1, ret1.at("/data/totalQty").asInt());
        assertEquals(199.00, ret1.at("/data/totalAmount").asDouble(), 0.001);

        JsonNode after1 = detail(token, orderId);
        assertEquals("partial_returned", after1.at("/data/order/status").asText());
        assertEquals(1, after1.at("/data/order/returnedQty").asInt(), "原单已退件数应回落");
        assertEquals(1, after1.at("/data/items/0/returnedQty").asInt());

        // ② 再退到可退上限：item1 再退 2 件（共 3 件全退）
        JsonNode ret2 = submitReturn(token, "req-ret-r2", orderId, "partial",
            "[{\"orderItemId\":" + item1 + ",\"qty\":2}]");
        assertEquals(200, ret2.get("code").asInt(), "再退失败：" + ret2);

        // ③ 超退拦截：item1 已无 可退
        JsonNode over = submitReturn(token, "req-ret-r3", orderId, "partial",
            "[{\"orderItemId\":" + item1 + ",\"qty\":1}]");
        assertEquals(500, over.get("code").asInt());
        assertTrue(over.get("msg").asText().contains("可退数量不足"), "应提示可退数量不足：" + over);

        // ④ 整单作废：退掉 item2 剩余 2 件
        JsonNode voided = submitReturn(token, "req-ret-r4", orderId, "void", null);
        assertEquals(200, voided.get("code").asInt(), "整单作废失败：" + voided);
        assertEquals(2, voided.at("/data/totalQty").asInt(), "作废只退 item2 剩余 2 件");

        JsonNode afterVoid = detail(token, orderId);
        assertEquals("voided", afterVoid.at("/data/order/status").asText());
        assertEquals(5, afterVoid.at("/data/order/returnedQty").asInt(), "已退合计 3+2=5");

        // ⑤ 终态不可再退
        JsonNode again = submitReturn(token, "req-ret-r5", orderId, "void", null);
        assertEquals(500, again.get("code").asInt());
        assertTrue(again.get("msg").asText().contains("不可退货"), "终态再退应拒绝：" + again);
    }

    @Test
    @DisplayName("幂等：同 requestId 重复退货返回原退货单，不重复扣可退数量")
    void idempotentReturn() throws Exception {
        String token = login("store", null);
        long orderId = submitOrder(token, "req-ret-idem", "[{\"barcode\":\"690000000001\",\"qty\":2}]");
        long itemId = detail(token, orderId).at("/data/items/0/id").asLong();

        JsonNode first = submitReturn(token, "req-ret-idem-r", orderId, "partial",
            "[{\"orderItemId\":" + itemId + ",\"qty\":1}]");
        JsonNode second = submitReturn(token, "req-ret-idem-r", orderId, "partial",
            "[{\"orderItemId\":" + itemId + ",\"qty\":1}]");
        assertFalse(first.at("/data/duplicated").asBoolean());
        assertTrue(second.at("/data/duplicated").asBoolean(), "重复退货应标记 duplicated");
        assertEquals(first.at("/data/returnId").asLong(), second.at("/data/returnId").asLong());

        JsonNode after = detail(token, orderId);
        assertEquals(1, after.at("/data/order/returnedQty").asInt(), "幂等退货不应重复扣减");
    }

    @Test
    @DisplayName("店员可退、商家只读不可退")
    void staffCanReturnMerchantCannot() throws Exception {
        String staffToken = login("staff", "王小花");
        long orderId = submitOrder(staffToken, "req-ret-staff", "[{\"barcode\":\"690000000001\",\"qty\":1}]");
        long itemId = detail(staffToken, orderId).at("/data/items/0/id").asLong();
        JsonNode byStaff = submitReturn(staffToken, "req-ret-staff-r", orderId, "partial",
            "[{\"orderItemId\":" + itemId + ",\"qty\":1}]");
        assertEquals(200, byStaff.get("code").asInt(), "店员退货应允许：" + byStaff);

        String merchantToken = login("merchant", null);
        JsonNode byMerchant = submitReturn(merchantToken, "req-ret-mer-r", orderId, "void", null);
        assertEquals(403, byMerchant.get("code").asInt(), "商家退货应被拒：" + byMerchant);
    }

    @Test
    @DisplayName("ERP 异步推送：销售单与退货单最终同步成功（Demo ERP）")
    void erpAsyncPush() throws Exception {
        String token = login("store", null);
        long orderId = submitOrder(token, "req-ret-erp", "[{\"barcode\":\"690000000001\",\"qty\":1}]");
        long itemId = detail(token, orderId).at("/data/items/0/id").asLong();
        JsonNode ret = submitReturn(token, "req-ret-erp-r", orderId, "partial",
            "[{\"orderItemId\":" + itemId + ",\"qty\":1}]");
        assertEquals(200, ret.get("code").asInt());

        Thread.sleep(1500);
        JsonNode after = detail(token, orderId);
        assertEquals("success", after.at("/data/order/erpSyncStatus").asText(),
            "Demo ERP 销售单应推送成功：" + after);
    }
}
