package org.dromara.fawrs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.fawrs.billing.service.BillingParamService;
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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 计费核心集成测试：报单扣件 / 退货退回 / 幂等 / 并发一致性 / 对账 / 欠费拦截 / 阈值自调
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class BillingIntegrationTest {

    private static final String CLIENT_ID = "fawrsapp";
    private static final String TENANT = "100001";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private BillingService billingService;
    @Autowired
    private BillingParamService billingParamService;

    private HttpHeaders auth(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("Authorization", "Bearer " + token);
        headers.add("clientid", CLIENT_ID);
        return headers;
    }

    private String login() throws Exception {
        MvcResult result = mockMvc.perform(post("/store-api/auth/login")
                .header("clientid", CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identity\":\"store\",\"code\":\"S001\",\"password\":\"123456\"}"))
            .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
            .at("/data/access_token").asText();
    }

    private JsonNode submit(String token, String requestId, int qty) throws Exception {
        MvcResult result = mockMvc.perform(post("/store-api/sale/submit")
                .headers(auth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"requestId\":\"" + requestId + "\",\"source\":\"scan\","
                    + "\"items\":[{\"barcode\":\"690000000001\",\"qty\":" + qty + "}]}"))
            .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private long firstItemId(String token, long orderId) throws Exception {
        MvcResult result = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/store-api/sale/" + orderId).headers(auth(token)))
            .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
            .at("/data/items/0/id").asLong();
    }

    @Test
    @DisplayName("报单扣件→幂等→退货退回→对账（流水合计=余额）")
    void chargeAndReturn() throws Exception {
        String token = login();
        // 先充值 100 件
        billingService.charge(TENANT, "recharge:init", "recharge_manual", "INIT001", 100, "tester", "测试初始化");

        JsonNode created = submit(token, "req-bill-001", 3);
        assertEquals(200, created.at("/code").asInt());
        long orderId = created.at("/data/orderId").asLong();
        assertEquals(97, billingService.balance(TENANT), "报 3 件扣 3");

        // 同 requestId 重复提交 → 幂等不重复扣
        JsonNode dup = submit(token, "req-bill-001", 3);
        assertTrue(dup.at("/data/duplicated").asBoolean());
        assertEquals(97, billingService.balance(TENANT), "重复提交不重复扣费");

        // 退 1 件 → 退回 1
        mockMvc.perform(post("/store-api/sale/return")
                .headers(auth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"requestId\":\"req-bill-ret1\",\"orderId\":" + orderId + ",\"type\":\"partial\","
                    + "\"items\":[{\"orderItemId\":" + firstItemId(token, orderId) + ",\"qty\":1}]}"))
            .andExpect(status().isOk());
        assertEquals(98, billingService.balance(TENANT), "退 1 件退回 1");

        assertTrue(billingService.reconcile(TENANT), "对账：流水合计=余额");
    }

    @Test
    @DisplayName("并发扣费一致性：10 线程各扣 1 件，余额精确")
    void concurrentCharge() throws Exception {
        billingService.charge(TENANT, "recharge:conc", "recharge_manual", "INIT002", 1000, "tester", "并发初始化");
        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final int index = i;
            futures.add(pool.submit(() -> {
                ready.countDown();
                try {
                    start.await(5, TimeUnit.SECONDS);
                    // 模拟并发下单扣费（独立 requestId；无线程事务时 service 自起事务）
                    billingService.charge(TENANT, "conc:" + index, "sale", "CONC" + index, -1, null, "并发扣费");
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }));
        }
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        for (Future<?> future : futures) {
            future.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();
        assertEquals(990, billingService.balance(TENANT), "10 并发各扣 1 件");
        assertTrue(billingService.reconcile(TENANT), "并发后对账一致");
    }

    @Test
    @DisplayName("欠费拦截：开关打开且低于 -欠费额度 → 暂停上报")
    void blockOnOverdraft() throws Exception {
        String token = login();
        // 默认开关关闭：余额为 0 也可提交（只提醒）
        JsonNode ok = submit(token, "req-bill-b0", 1);
        assertEquals(200, ok.at("/code").asInt(), "默认不拦截");
        assertEquals(-1, billingService.balance(TENANT));

        // 打开拦截 + 欠费额度 0 → 当前 -1 < 0 应被拦截
        org.dromara.fawrs.billing.domain.TenantBillingConfig config = new org.dromara.fawrs.billing.domain.TenantBillingConfig();
        config.setTenantId(TENANT);
        config.setBlockOnOverdraft("1");
        config.setOverdraftLimit(0);
        config.setAlertThreshold(100);
        config.setPricePerItem(new java.math.BigDecimal("0.05"));
        billingParamService.saveTenantConfig(config);

        JsonNode blocked = submit(token, "req-bill-b1", 1);
        assertTrue(blocked.at("/code").asInt() != 200, "欠费拦截生效：" + blocked);
        assertTrue(blocked.toString().contains("计费余额不足"), "拦截提示");

        // 放宽欠费额度到 5 → -1 >= -5 放行
        config.setOverdraftLimit(5);
        billingParamService.saveTenantConfig(config);
        JsonNode pass = submit(token, "req-bill-b2", 1);
        assertEquals(200, pass.at("/code").asInt(), "额度内放行");
    }

    @Test
    @DisplayName("阈值自调：范围内成功，越界拒绝")
    void thresholdRange() {
        billingParamService.updateThreshold(TENANT, 200);
        assertEquals(200, billingParamService.resolve(TENANT).alertThreshold());
        assertThrows(Exception.class, () -> billingParamService.updateThreshold(TENANT, 10), "低于下限应拒绝");
        assertThrows(Exception.class, () -> billingParamService.updateThreshold(TENANT, 9999), "高于上限应拒绝");
        assertEquals(200, billingParamService.resolve(TENANT).alertThreshold(), "越界后保持原值");
    }

    @Test
    @DisplayName("参数解析：平台默认 vs 租户覆盖")
    void paramResolve() {
        BillingParamService.EffectiveParams defaults = billingParamService.resolve(TENANT);
        assertEquals(100, defaults.alertThreshold(), "默认阈值 100");
        assertEquals(0, defaults.overdraftLimit(), "默认欠费额度 0");
        assertEquals(50, defaults.thresholdMin());
        assertEquals(500, defaults.thresholdMax());

        org.dromara.fawrs.billing.domain.TenantBillingConfig config = new org.dromara.fawrs.billing.domain.TenantBillingConfig();
        config.setTenantId(TENANT);
        config.setBlockOnOverdraft("1");
        config.setOverdraftLimit(20);
        config.setAlertThreshold(300);
        config.setPricePerItem(new java.math.BigDecimal("0.08"));
        billingParamService.saveTenantConfig(config);

        BillingParamService.EffectiveParams override = billingParamService.resolve(TENANT);
        assertEquals(300, override.alertThreshold(), "租户覆盖阈值");
        assertEquals(20, override.overdraftLimit(), "租户覆盖欠费额度");
        assertTrue(override.blockOnOverdraft(), "租户覆盖拦截开关");
        assertEquals(new java.math.BigDecimal("0.0800"), override.pricePerItem(), "租户覆盖单价");
    }
}
