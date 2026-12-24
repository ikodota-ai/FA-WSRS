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
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * M7 通道切换核查（mock 模式）集成测试：五通道全 OK、结构完整、批发商越权 403
 * 对应 deploy/channel-check.py 的服务端：mock 模式下脚本必须全绿
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class IntegrationCheckIntegrationTest {

    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final Set<String> EXPECTED_CHANNELS = Set.of("pay", "sms", "mp", "ocr", "wechatopen");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private org.dromara.fawrs.qrcode.mapper.TenantWeworkConfigMapper tenantWeworkConfigMapper;
    @Autowired
    private org.dromara.fawrs.qrcode.service.TenantWeworkConfigService tenantWeworkConfigService;

    @Test
    @DisplayName("mock 模式五通道核查全 OK（支付下单查单/短信/公众号/OCR/第三方平台）+ 越权 403")
    void mockChannelsAllGreen() throws Exception {
        String platformToken = login("000000", "admin", "admin123");
        JsonNode resp = call(platformToken, "/fawrs/platform/integration/check");
        assertEquals(200, resp.get("code").asInt(), "通道核查失败：" + resp);

        Set<String> seen = new HashSet<>();
        for (JsonNode channel : resp.at("/data/channels")) {
            String name = channel.get("channel").asText();
            seen.add(name);
            assertEquals("OK", channel.get("status").asText(), name + " 应 OK：" + channel);
            assertTrue(channel.has("provider") && channel.has("message") && channel.has("latencyMs"), "结构完整：" + channel);
            assertTrue(channel.get("message").asText().length() > 0, "应有原因说明：" + channel);
        }
        assertEquals(EXPECTED_CHANNELS, seen, "应覆盖五通道");
        assertTrue(resp.at("/data/summary").asText().contains("FAIL 0"), "mock 模式不应有 FAIL：" + resp);

        // 批发商越权 → 403
        String csaToken = login("100001", "csa", "123456");
        JsonNode forbidden = call(csaToken, "/fawrs/platform/integration/check");
        assertEquals(403, forbidden.get("code").asInt(), "批发商访问通道核查应 403：" + forbidden);
    }

    @Test
    @DisplayName("租户级企微核查：留空=Mock OK；真实通道缺出款/接待要素=501 且不降级")
    void tenantWeworkCheck() throws Exception {
        String platformToken = login("000000", "admin", "admin123");
        org.dromara.common.tenant.helper.TenantHelper.ignore(() -> tenantWeworkConfigMapper.delete(
            new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<org.dromara.fawrs.qrcode.domain.TenantWeworkConfig>()
                .eq(org.dromara.fawrs.qrcode.domain.TenantWeworkConfig::getTenantId, "100001")));
        try {
            // 留空 → mock 降级 OK
            JsonNode empty = call(platformToken, "/fawrs/platform/integration/check?tenantId=100001");
            JsonNode mockChannel = findChannel(empty, "tenant-wework[100001]");
            assertEquals("OK", mockChannel.get("status").asText(), mockChannel.toString());
            assertEquals("mock", mockChannel.get("provider").asText());
            assertTrue(mockChannel.get("message").asText().contains("模拟"), mockChannel.toString());

            // 仅保存基础字段，接待成员与旧版红包出款要素不全 → 501，不能显示 Mock 降级
            tenantWeworkConfigService.save("100001", "wework", "wwcheck", "secret-check", "1600000001",
                "v3key-check", null, null, null, "1000002", "cb-token-check", "cb-aeskey-check-43bytes-abcdefghijklmnopqrs");
            JsonNode wework = call(platformToken, "/fawrs/platform/integration/check?tenantId=100001");
            JsonNode weworkChannel = findChannel(wework, "tenant-wework[100001]");
            assertEquals("501", weworkChannel.get("status").asText(), weworkChannel.toString());
            assertEquals("wework", weworkChannel.get("provider").asText());
            assertTrue(weworkChannel.get("message").asText().contains("不会自动降级 Mock"), weworkChannel.toString());
            assertTrue(weworkChannel.get("message").asText().contains("payAgentId"), weworkChannel.toString());
        } finally {
            org.dromara.common.tenant.helper.TenantHelper.ignore(() -> tenantWeworkConfigMapper.delete(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<org.dromara.fawrs.qrcode.domain.TenantWeworkConfig>()
                    .eq(org.dromara.fawrs.qrcode.domain.TenantWeworkConfig::getTenantId, "100001")));
        }
    }

    private JsonNode findChannel(JsonNode resp, String name) {
        for (JsonNode channel : resp.at("/data/channels")) {
            if (name.equals(channel.get("channel").asText())) {
                return channel;
            }
        }
        throw new AssertionError("缺少通道 " + name + "：" + resp);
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

    private JsonNode call(String token, String url) throws Exception {
        MvcResult result = mockMvc.perform(get(url).headers(auth(token)))
            .andExpect(status().isOk()).andReturn();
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
