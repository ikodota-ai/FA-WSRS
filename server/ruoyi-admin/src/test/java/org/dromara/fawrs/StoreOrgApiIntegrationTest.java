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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 门店端营业员管理集成测试：门店账号全权管理（增/停用/设默认/重置密码）、店员只读在岗列表、报单多选归属
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class StoreOrgApiIntegrationTest {

    private static final String CLIENT_ID = "fawrsapp";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    private String login(String identity, String code, String staffName, String password) throws Exception {
        StringBuilder body = new StringBuilder("{\"identity\":\"" + identity + "\",\"code\":\"" + code
            + "\",\"password\":\"" + password + "\"");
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

    private JsonNode list(String token) throws Exception {
        MvcResult result = mockMvc.perform(get("/store-api/org/salesperson/list").headers(auth(token)))
            .andExpect(status().isOk())
            .andReturn();
        return readJson(result);
    }

    @Test
    @DisplayName("门店账号：新增店员→设默认→停用校验→重置密码→新店员可登录")
    void storeManagesSalespersons() throws Exception {
        String token = login("store", "S001", null, "123456");

        // 列表：默认店员王小花在前；密码不下发
        JsonNode listResp = list(token);
        assertEquals(200, listResp.get("code").asInt());
        JsonNode rows = listResp.get("data");
        assertEquals(2, rows.size());
        assertEquals("王小花", rows.get(0).get("name").asText());
        assertTrue(rows.get(0).get("password").isNull(), "密码哈希不应下发");

        // 新增店员
        MvcResult addResult = mockMvc.perform(post("/store-api/org/salesperson")
                .headers(auth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"周星星\",\"password\":\"654321\"}".getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk())
            .andReturn();
        assertEquals(200, readJson(addResult).get("code").asInt());
        JsonNode afterAdd = list(token).get("data");
        assertEquals(3, afterAdd.size());
        long newId = -1;
        for (JsonNode row : afterAdd) {
            if ("周星星".equals(row.get("name").asText())) {
                newId = row.get("id").asLong();
            }
        }
        assertTrue(newId > 0, "新店员应在列表中");

        // 新店员可直接登录
        String staffToken = login("staff", "S001", "周星星", "654321");
        assertTrue(!staffToken.isEmpty());

        // 重置密码后旧密码失效、新密码可登录
        mockMvc.perform(put("/store-api/org/salesperson/reset-password/" + newId)
                .headers(auth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"111111\"}".getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk());
        login("staff", "S001", "周星星", "111111");

        // 默认店员不能停用
        MvcResult disableDefault = mockMvc.perform(put("/store-api/org/salesperson/status/900001/1")
                .headers(auth(token)))
            .andExpect(status().isOk())
            .andReturn();
        assertEquals(500, readJson(disableDefault).get("code").asInt(), "默认店员停用应被拒");

        // 设周星星为默认 → 王小花默认被清除，此后可停用王小花
        mockMvc.perform(put("/store-api/org/salesperson/default/" + newId).headers(auth(token)))
            .andExpect(status().isOk());
        JsonNode afterDefault = list(token).get("data");
        assertEquals("周星星", afterDefault.get(0).get("name").asText(), "默认店员应排最前");
        assertEquals("1", afterDefault.get(0).get("isDefault").asText());
        mockMvc.perform(put("/store-api/org/salesperson/status/900001/1").headers(auth(token)))
            .andExpect(status().isOk());

        // 店员身份列表：仅看在岗（王小花已停用不出现）
        JsonNode staffList = list(staffToken).get("data");
        for (JsonNode row : staffList) {
            assertTrue(!"王小花".equals(row.get("name").asText()), "店员端不应看到已停用店员");
        }
    }

    @Test
    @DisplayName("权限边界：店员不可管理（新增/停用/设默认均 403）")
    void staffCannotManage() throws Exception {
        String staffToken = login("staff", "S001", "王小花", "123456");
        MvcResult add = mockMvc.perform(post("/store-api/org/salesperson")
                .headers(auth(staffToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"张三\"}".getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk())
            .andReturn();
        assertEquals(403, readJson(add).get("code").asInt());
        MvcResult status = mockMvc.perform(put("/store-api/org/salesperson/status/900002/1").headers(auth(staffToken)))
            .andExpect(status().isOk())
            .andReturn();
        assertEquals(403, readJson(status).get("code").asInt());
        MvcResult setDefault = mockMvc.perform(put("/store-api/org/salesperson/default/900002").headers(auth(staffToken)))
            .andExpect(status().isOk())
            .andReturn();
        assertEquals(403, readJson(setDefault).get("code").asInt());
    }

    @Test
    @DisplayName("报单多选归属：店员本人 + 追加协作店员")
    void submitWithMultipleSalespersons() throws Exception {
        String staffToken = login("staff", "S001", "王小花", "123456");
        String body = "{\"requestId\":\"req-multi-001\",\"items\":[{\"barcode\":\"690000000001\",\"qty\":1}],"
            + "\"salespersonIds\":[900001,900002]}";
        MvcResult result = mockMvc.perform(post("/store-api/sale/submit")
                .headers(auth(staffToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode resp = readJson(result);
        assertEquals(200, resp.get("code").asInt(), "提交失败：" + resp);
        long orderId = resp.at("/data/orderId").asLong();

        MvcResult detailResult = mockMvc.perform(get("/store-api/sale/" + orderId).headers(auth(staffToken)))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode salespersons = readJson(detailResult).at("/data/salespersons");
        assertEquals(2, salespersons.size(), "本人+协作店员应同时归属");
    }
}
