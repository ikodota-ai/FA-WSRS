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
import org.springframework.mock.web.MockMultipartFile;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * OCR 报销售集成测试：识别草稿（Mock 走真实解析器）→ 确认提交 → 自动建档 + 报销售一体（PRD 4.2）
 * <p>测试环境默认 ocr=mock / erp=demo：OCR 草稿建档与 ERP 商品查询建档两条兜底链路均覆盖</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class OcrSaleIntegrationTest {

    private static final String CLIENT_ID = "fawrsapp";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    private String loginStore() throws Exception {
        MvcResult result = mockMvc.perform(post("/store-api/auth/login")
                .header("clientid", CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identity\":\"store\",\"code\":\"S001\",\"password\":\"123456\"}"
                    .getBytes(StandardCharsets.UTF_8)))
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

    private JsonNode submit(String token, String requestId, String itemsJson) throws Exception {
        String body = "{\"requestId\":\"" + requestId + "\",\"source\":\"ocr\",\"items\":" + itemsJson + "}";
        MvcResult result = mockMvc.perform(post("/store-api/sale/submit")
                .headers(auth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk())
            .andReturn();
        return readJson(result);
    }

    @Test
    @DisplayName("OCR 识别：上传图片返回结构化草稿（Mock 提供原文，真实 TagParser 解析）+ 原图留存")
    void recognizeReturnsDraft() throws Exception {
        String token = loginStore();
        MockMultipartFile file = new MockMultipartFile("file", "tag.jpg", "image/jpeg",
            "fake-tag-image-bytes".getBytes(StandardCharsets.UTF_8));
        MvcResult result = mockMvc.perform(multipart("/store-api/ocr/recognize").file(file).headers(auth(token)))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode resp = readJson(result);
        assertEquals(200, resp.get("code").asInt(), "识别失败：" + resp);
        JsonNode data = resp.get("data");
        assertTrue(data.get("mock").asBoolean(), "Mock 识别应标记 mock=true");
        assertEquals("6990000100018", data.get("barcode").asText());
        assertEquals("DEMO1001", data.get("productCode").asText());
        assertEquals("黑色", data.get("colorName").asText());
        assertEquals(3, data.at("/sizeNames").size(), "尺码 39-41 应展开为 3 个");
        assertEquals(199.00, data.get("retailPrice").asDouble(), 0.001);
        assertTrue(data.get("image").asText().startsWith("ocr/"), "原图应留存：" + data);
        assertFalse(data.get("imageUrl").asText().isEmpty(), "应返回可访问 URL");
    }

    @Test
    @DisplayName("OCR 草稿建档：未知条码 + 人工核对草稿 → 自动建档并完成报销售；二次提交直接命中")
    void ocrDraftCreatesProductAndSubmits() throws Exception {
        String token = loginStore();
        String barcode = "6880000000099";
        String items = "[{\"barcode\":\"" + barcode + "\",\"qty\":2,\"productCode\":\"OCR-88\",\"productName\":\"OCR帆布鞋\","
            + "\"colorName\":\"白色\",\"sizeName\":\"38\",\"retailPrice\":\"129.50\",\"ocrImage\":\"ocr/2026/10/x.jpg\"}]";
        JsonNode resp = submit(token, "req-ocr-001", items);
        assertEquals(200, resp.get("code").asInt(), "草稿提交失败：" + resp);
        JsonNode data = resp.get("data");
        assertEquals(2, data.get("totalQty").asInt());
        assertEquals(259.00, data.get("totalAmount").asDouble(), 0.001, "金额=草稿吊牌价×数量");
        assertEquals("ocr", data.get("source").asText());

        // 建档生效：条码可直接解析（货号冲突回退/快照字段正确）
        MvcResult resolveResult = mockMvc.perform(get("/store-api/sale/resolve/" + barcode).headers(auth(token)))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode resolved = readJson(resolveResult);
        assertEquals(200, resolved.get("code").asInt(), "建档后应可解析：" + resolved);
        assertEquals("OCR帆布鞋", resolved.at("/data/productName").asText());
        assertEquals("白色", resolved.at("/data/colorName").asText());
        assertEquals("38", resolved.at("/data/sizeName").asText());
        assertEquals(129.50, resolved.at("/data/retailPrice").asDouble(), 0.001);

        // 二次提交无需草稿：直接命中已建档案
        JsonNode second = submit(token, "req-ocr-002", "[{\"barcode\":\"" + barcode + "\",\"qty\":1}]");
        assertEquals(200, second.get("code").asInt(), "二次提交应直接命中：" + second);
        assertEquals(129.50, second.get("data").get("totalAmount").asDouble(), 0.001);
    }

    @Test
    @DisplayName("ERP 建档：未知条码且无草稿 → Demo ERP 商品查询拉取建档后完成报销售")
    void erpProductCreatesAndSubmits() throws Exception {
        String token = loginStore();
        JsonNode resp = submit(token, "req-erp-001", "[{\"barcode\":\"ERP000000001\",\"qty\":3}]");
        assertEquals(200, resp.get("code").asInt(), "ERP 建档提交失败：" + resp);
        assertEquals(777.00, resp.get("data").get("totalAmount").asDouble(), 0.001, "金额=ERP吊牌价259×3");

        MvcResult resolveResult = mockMvc.perform(get("/store-api/sale/resolve/ERP000000001").headers(auth(token)))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode resolved = readJson(resolveResult);
        assertEquals("ERP-Demo运动鞋", resolved.at("/data/productName").asText());
        assertEquals(259.00, resolved.at("/data/retailPrice").asDouble(), 0.001);
    }

    @Test
    @DisplayName("兜底失败：ERP 未查到且无草稿 → 明确报条码未建档")
    void unknownBarcodeStillRejected() throws Exception {
        String token = loginStore();
        JsonNode resp = submit(token, "req-ocr-miss", "[{\"barcode\":\"699999999998\",\"qty\":1}]");
        assertEquals(500, resp.get("code").asInt());
        assertTrue(resp.get("msg").asText().contains("未建档"), "应提示条码未建档：" + resp);
    }
}
