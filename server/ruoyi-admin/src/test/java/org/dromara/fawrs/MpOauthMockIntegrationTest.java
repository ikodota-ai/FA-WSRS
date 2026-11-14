package org.dromara.fawrs;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.notify.domain.TenantNotify;
import org.dromara.fawrs.notify.mapper.TenantNotifyMapper;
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
 * M7 公众号 openid 收集（mock 通道）集成测试
 * 绑定链接生成 → mock 回跳 → openid 回写 tenant_notify（保留手机号）→ state 一次性 → 无效 state 拒绝
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class MpOauthMockIntegrationTest {

    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String PLATFORM = "000000";
    private static final String TENANT_A = "100001";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private TenantNotifyMapper tenantNotifyMapper;

    @Test
    @DisplayName("openid 绑定链路：mock 回跳回写（保留手机号）→ state 一次性核销 → 无效 state 拒绝")
    void mockOauthBindFlow() throws Exception {
        // 0. 平台预置接收人手机号（验证 openid 回写不清空手机号）
        String platformToken = login(PLATFORM, "admin", "admin123");
        JsonNode preset = call(platformToken, "PUT", "/fawrs/platform/notify/receiver/" + TENANT_A,
            "{\"notifyOpenid\":\"\",\"notifyPhone\":\"13800001111\"}");
        assertEquals(200, preset.get("code").asInt(), "预置接收人失败：" + preset);

        // 1. 批发商生成绑定链接（mock:// 带 state）
        String csaToken = login(TENANT_A, "csa", "123456");
        JsonNode oauth = call(csaToken, "GET", "/fawrs/notify/oauth-url", null);
        assertEquals(200, oauth.get("code").asInt(), "生成绑定链接失败：" + oauth);
        String url = oauth.at("/data/url").asText();
        assertTrue(url.startsWith("mock://mp/oauth?tenant=" + TENANT_A + "&state="), "mock 绑定链接：" + url);
        String state = url.substring(url.indexOf("&state=") + 7);

        // 2. mock 回跳 → openid 回写、手机号保留
        MvcResult callback = mockMvc.perform(get("/fawrs/mp/oauth/mock-callback").param("state", state))
            .andExpect(status().isOk()).andReturn();
        assertTrue(callback.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("绑定成功"),
            "回跳应成功：" + callback.getResponse().getContentAsString(StandardCharsets.UTF_8));
        TenantNotify row = receiverRow(TENANT_A);
        assertTrue(row.getNotifyOpenid() != null && row.getNotifyOpenid().startsWith("oMOCK_"), "openid 应回写：" + row);
        assertEquals("13800001111", row.getNotifyPhone(), "手机号应保留");

        // 3. state 一次性：重复回跳拒绝
        MvcResult replay = mockMvc.perform(get("/fawrs/mp/oauth/mock-callback").param("state", state))
            .andExpect(status().isOk()).andReturn();
        assertTrue(replay.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("绑定失败"), "state 应一次性");

        // 4. 伪造 state 拒绝
        MvcResult forged = mockMvc.perform(get("/fawrs/mp/oauth/mock-callback").param("state", "forged-state"))
            .andExpect(status().isOk()).andReturn();
        assertTrue(forged.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("绑定失败"), "伪造 state 应拒绝");

        // 5. 批发商可见回写结果
        JsonNode receiver = call(csaToken, "GET", "/fawrs/notify/receiver", null);
        assertTrue(receiver.at("/data/notifyOpenid").asText().startsWith("oMOCK_"), "接收人 openid：" + receiver);
    }

    private TenantNotify receiverRow(String tenantId) {
        return TenantHelper.ignore(() -> tenantNotifyMapper.selectOne(new LambdaQueryWrapper<TenantNotify>()
            .eq(TenantNotify::getTenantId, tenantId)));
    }

    private String login(String tenantId, String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                .header("clientid", ADMIN_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"tenantId\":\"" + tenantId + "\",\"username\":\"" + username + "\",\"password\":\""
                    + password + "\",\"clientId\":\"" + ADMIN_CLIENT_ID + "\",\"grantType\":\"password\"}")
                    .getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = readJson(result);
        assertEquals(200, root.get("code").asInt(), "登录失败(" + tenantId + "/" + username + ")：" + root);
        return root.at("/data/access_token").asText();
    }

    private JsonNode call(String token, String method, String url, String body) throws Exception {
        var request = switch (method) {
            case "POST" -> post(url);
            case "PUT" -> put(url);
            default -> get(url);
        };
        request.headers(auth(token));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body.getBytes(StandardCharsets.UTF_8));
        }
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        return readJson(result);
    }

    private HttpHeaders auth(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("clientid", ADMIN_CLIENT_ID);
        headers.add("Authorization", "Bearer " + token);
        return headers;
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
