package org.dromara.fawrs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.fawrs.billing.service.BillingService;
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
 * 充值链路集成测试：档位 → 创建支付单 → Mock 回调幂等到账 → 流水/余额 → 厂家代付拦截 → 阈值自调
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class RechargeFlowIntegrationTest {

    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String TENANT = "100001";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private BillingService billingService;

    private HttpHeaders adminAuth(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("Authorization", "Bearer " + token);
        headers.add("clientid", ADMIN_CLIENT_ID);
        return headers;
    }

    private String adminLogin(String tenantId, String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                .header("clientid", ADMIN_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"tenantId\":\"" + tenantId + "\",\"username\":\"" + username + "\",\"password\":\"123456\","
                    + "\"clientId\":\"" + ADMIN_CLIENT_ID + "\",\"grantType\":\"password\"}"))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, root.at("/code").asInt(), "管理员登录失败：" + root);
        return root.at("/data/access_token").asText();
    }

    private JsonNode adminGet(String token, String url) throws Exception {
        MvcResult result = mockMvc.perform(get(url).headers(adminAuth(token)))
            .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("在线充值：档位→下单→Mock回调幂等到账（买+送）→流水余额一致")
    void rechargeFlow() throws Exception {
        String token = adminLogin(TENANT, "csa");

        // 1) 总览：初始余额 0、非厂家代付
        JsonNode overview = adminGet(token, "/fawrs/billing/overview");
        assertEquals(0, overview.at("/data/balance").asInt(), "初始余额 0");
        assertEquals(100, overview.at("/data/alertThreshold").asInt(), "默认阈值 100");
        assertTrue(!overview.at("/data/factoryPaid").asBoolean(), "无厂家");

        // 2) 档位列表（V7 种子 3 档全部上架）
        JsonNode packages = adminGet(token, "/fawrs/billing/packages");
        assertTrue(packages.at("/data").size() >= 3, "上架档位");
        long packageId = packages.at("/data/0/id").asLong();
        int buyQty = packages.at("/data/0/buyQty").asInt();
        int giftQty = packages.at("/data/0/giftQty").asInt();

        // 3) 创建支付单（Mock codeUrl）
        MvcResult createResult = mockMvc.perform(post("/fawrs/billing/recharge/" + packageId)
                .headers(adminAuth(token)))
            .andExpect(status().isOk()).andReturn();
        JsonNode created = objectMapper.readTree(createResult.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, created.at("/code").asInt(), "下单失败：" + created);
        String orderNo = created.at("/data/orderNo").asText();
        assertTrue(created.at("/data/codeUrl").asText().startsWith("mock://"), "Mock 支付凭证");

        // 4) Mock 回调到账：买+送件数入账
        MvcResult notifyResult = mockMvc.perform(post("/fawrs/pay/mock-notify")
                .headers(adminAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderNo\":\"" + orderNo + "\"}"))
            .andExpect(status().isOk()).andReturn();
        JsonNode notified = objectMapper.readTree(notifyResult.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, notified.at("/code").asInt(), "回调失败：" + notified);
        assertEquals(buyQty + giftQty, billingService.balance(TENANT), "买+送件数到账");

        // 5) 重复回调幂等：余额不变
        mockMvc.perform(post("/fawrs/pay/mock-notify")
                .headers(adminAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderNo\":\"" + orderNo + "\"}"))
            .andExpect(status().isOk());
        assertEquals(buyQty + giftQty, billingService.balance(TENANT), "重复回调不重复入账");

        // 6) 支付单状态 paid + 流水类型 recharge_online
        JsonNode order = adminGet(token, "/fawrs/billing/pay-order/" + orderNo);
        assertEquals("paid", order.at("/data/status").asText(), "支付单已支付");
        JsonNode flows = adminGet(token, "/fawrs/billing/flows?bizType=recharge_online");
        assertTrue(flows.at("/rows/0/changeQty").asInt() == buyQty + giftQty, "充值流水");
        assertTrue(billingService.reconcile(TENANT), "对账一致");

        // 7) 阈值自调（范围内成功 / 越界拒绝）
        MvcResult thresholdOk = mockMvc.perform(put("/fawrs/billing/threshold")
                .headers(adminAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"threshold\":200}"))
            .andExpect(status().isOk()).andReturn();
        assertEquals(200, objectMapper.readTree(thresholdOk.getResponse().getContentAsString(StandardCharsets.UTF_8)).at("/code").asInt());
        MvcResult thresholdBad = mockMvc.perform(put("/fawrs/billing/threshold")
                .headers(adminAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"threshold\":10}"))
            .andExpect(status().isOk()).andReturn();
        assertTrue(objectMapper.readTree(thresholdBad.getResponse().getContentAsString(StandardCharsets.UTF_8))
            .at("/code").asInt() != 200, "越界阈值拒绝");
    }

    @Autowired
    private org.dromara.fawrs.billing.service.BillingParamService billingParamService;

    private org.dromara.fawrs.billing.service.BillingParamService billingParamService() {
        return billingParamService;
    }
}
