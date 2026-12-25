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
 * 销售流程集成测试：门店端登录 → 即扫即报（同码合并/快照/幂等）→ 查单 → 租户隔离
 * <p>种子数据：租户A(100001) 门店S001/店员王小花/商品199元；租户B(100002) 门店S901/同条码商品299元；密码均 123456</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class SaleFlowIntegrationTest {

    private static final String CLIENT_ID = "fawrsapp";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    private String login(String identity, String code, String staffName) throws Exception {
        StringBuilder body = new StringBuilder("{\"identity\":\"" + identity + "\",\"code\":\"" + code
            + "\",\"password\":\"123456\"");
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

    private JsonNode submit(String token, String requestId, String itemsJson) throws Exception {
        return submit(token, requestId, itemsJson, "");
    }

    private JsonNode submit(String token, String requestId, String itemsJson, String extraFields) throws Exception {
        String extra = extraFields == null || extraFields.isBlank() ? "" : "," + extraFields;
        String body = "{\"requestId\":\"" + requestId + "\",\"items\":" + itemsJson + extra + "}";
        MvcResult result = mockMvc.perform(post("/store-api/sale/submit")
                .headers(auth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.getBytes(StandardCharsets.UTF_8)))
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

    private JsonNode page(String token) throws Exception {
        MvcResult result = mockMvc.perform(get("/store-api/sale/page").headers(auth(token)))
            .andExpect(status().isOk())
            .andReturn();
        return readJson(result);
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

    @Test
    @DisplayName("门店报销售：同码合并、吊牌价快照、金额计算、默认店员归属")
    void storeSubmitAndDetail() throws Exception {
        String token = login("store", "S001", null);
        JsonNode resp = submit(token, "req-store-001",
            "[{\"barcode\":\"690000000001\",\"qty\":2},{\"barcode\":\"690000000001\",\"qty\":1},{\"barcode\":\"690000000002\"}]");
        assertEquals(200, resp.get("code").asInt(), "提交失败：" + resp);
        JsonNode data = resp.get("data");
        assertFalse(data.get("duplicated").asBoolean());
        assertEquals(4, data.get("totalQty").asInt());
        assertEquals(796.00, data.get("totalAmount").asDouble(), 0.001);
        assertEquals("submitted", data.get("status").asText());

        JsonNode detailResp = detail(token, data.get("orderId").asLong());
        assertEquals(200, detailResp.get("code").asInt(), "查详情失败：" + detailResp);
        JsonNode items = detailResp.at("/data/items");
        assertEquals(2, items.size(), "同条码应合并为一条明细");
        assertEquals(3, items.get(0).get("qty").asInt());
        assertEquals(199.00, items.get(0).get("unitPrice").asDouble(), 0.001);
        assertEquals(597.00, items.get(0).get("amount").asDouble(), 0.001);
        assertEquals("KX001", items.get(0).get("productCode").asText());
        assertEquals(1, items.get(1).get("qty").asInt());
        JsonNode salespersons = detailResp.at("/data/salespersons");
        assertEquals(1, salespersons.size());
        assertEquals("王小花", salespersons.get(0).get("salespersonName").asText());
    }

    @Test
    @DisplayName("幂等：同 requestId 重复提交返回原单，不产生新单")
    void idempotentResubmit() throws Exception {
        String token = login("store", "S001", null);
        JsonNode first = submit(token, "req-idem-001", "[{\"barcode\":\"690000000001\",\"qty\":1}]").get("data");
        JsonNode second = submit(token, "req-idem-001", "[{\"barcode\":\"690000000001\",\"qty\":1}]").get("data");
        assertFalse(first.get("duplicated").asBoolean());
        assertTrue(second.get("duplicated").asBoolean(), "重复提交应标记 duplicated");
        assertEquals(first.get("orderId").asLong(), second.get("orderId").asLong(), "重复提交应返回原单");

        JsonNode pageResp = page(token);
        assertEquals(1, pageResp.get("total").asInt(), "幂等提交不应产生第二张单");
    }

    @Test
    @DisplayName("店员报销售：自动归属本人")
    void staffSubmitIncludesSelf() throws Exception {
        String token = login("staff", "S001", "王小花");
        JsonNode resp = submit(token, "req-staff-001", "[{\"barcode\":\"690000000002\",\"qty\":2}]");
        assertEquals(200, resp.get("code").asInt(), "提交失败：" + resp);
        long orderId = resp.get("data").get("orderId").asLong();

        JsonNode detailResp = detail(token, orderId);
        JsonNode salespersons = detailResp.at("/data/salespersons");
        assertEquals(1, salespersons.size(), "店员报单应自动归属本人");
        assertEquals("王小花", salespersons.get(0).get("salespersonName").asText());
    }

    @Test
    @DisplayName("商家代报：必须选择本人门店，可提交并查询名下单据")
    void merchantCanSubmitForOwnStore() throws Exception {
        String token = login("merchant", "M001", null);
        JsonNode resp = submit(token, "req-mer-001", "[{\"barcode\":\"690000000001\",\"qty\":1}]");
        assertEquals(500, resp.get("code").asInt(), "商家未选门店应被拒：" + resp);
        assertTrue(resp.get("msg").asText().contains("门店"), resp.get("msg").asText());

        resp = submit(token, "req-mer-002", "[{\"barcode\":\"690000000001\",\"qty\":1}]",
            "\"storeId\":900001,\"claimSalespersonId\":900002,\"salespersonIds\":[900001]");
        assertEquals(200, resp.get("code").asInt(), "商家选择本人门店后应可提交：" + resp);
        long orderId = resp.get("data").get("orderId").asLong();
        JsonNode detail = detail(token, orderId);
        assertEquals("王小花", detail.at("/data/salespersons/0/salespersonName").asText(),
            "业绩多选应仍只记录王小花，与领奖归属李小明独立");

        JsonNode pageResp = page(token);
        assertEquals(200, pageResp.get("code").asInt(), "商家查单应允许：" + pageResp);
        assertEquals(1, pageResp.get("total").asInt());
    }

    @Test
    @DisplayName("租户隔离：B 租户不可见 A 租户单据；同条码按各自租户解析")
    void tenantIsolation() throws Exception {
        String tokenA = login("store", "S001", null);
        JsonNode orderA = submit(tokenA, "req-iso-a", "[{\"barcode\":\"690000000001\",\"qty\":1}]").get("data");
        long orderIdA = orderA.get("orderId").asLong();

        String tokenB = login("store", "S901", null);
        assertEquals(0, page(tokenB).get("total").asInt(), "B 租户不应看到 A 租户单据");
        assertEquals(404, detail(tokenB, orderIdA).get("code").asInt(), "B 租户查 A 单据应 404");

        // 同条码 690000000001 在 B 租户吊牌价 299：按租户各自解析
        JsonNode respB = submit(tokenB, "req-iso-b", "[{\"barcode\":\"690000000001\",\"qty\":2}]");
        assertEquals(200, respB.get("code").asInt(), "B 租户提交失败：" + respB);
        assertEquals(598.00, respB.get("data").get("totalAmount").asDouble(), 0.001);
    }

    @Test
    @DisplayName("未建档条码：明确报错不误报")
    void rejectsUnknownBarcode() throws Exception {
        String token = login("store", "S001", null);
        JsonNode resp = submit(token, "req-miss-001", "[{\"barcode\":\"699999999999\",\"qty\":1}]");
        assertEquals(500, resp.get("code").asInt(), "未建档条码应报错：" + resp);
        assertTrue(resp.get("msg").asText().contains("未建档"), "错误信息应提示未建档：" + resp);
    }
}
