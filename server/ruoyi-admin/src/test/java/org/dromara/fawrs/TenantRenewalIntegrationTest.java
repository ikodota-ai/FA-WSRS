package org.dromara.fawrs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.fawrs.billing.service.BillingNotifyService;
import org.dromara.fawrs.billing.service.BillingParamService;
import org.dromara.fawrs.billing.service.BillingService;
import org.dromara.fawrs.subscription.RenewCommand;
import org.dromara.fawrs.subscription.TenantRenewalService;
import org.dromara.fawrs.subscription.TenantSubscriptionService;
import org.dromara.fawrs.subscription.domain.TenantRenewalRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class TenantRenewalIntegrationTest {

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
    @Autowired
    private TenantSubscriptionService subscriptionService;
    @Autowired
    private TenantRenewalService renewalService;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private BillingNotifyService billingNotifyService;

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

    private JsonNode submit(String token, String requestId) throws Exception {
        MvcResult result = mockMvc.perform(post("/store-api/sale/submit")
                .headers(auth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"requestId\":\"" + requestId + "\",\"source\":\"scan\","
                    + "\"items\":[{\"barcode\":\"690000000001\",\"qty\":2}]}"))
            .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private long firstItemId(String token, long orderId) throws Exception {
        MvcResult result = mockMvc.perform(get("/store-api/sale/" + orderId).headers(auth(token)))
            .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
            .at("/data/items/0/id").asLong();
    }

    private void changeMode(String mode) {
        org.dromara.fawrs.billing.domain.TenantBillingConfig config =
            new org.dromara.fawrs.billing.domain.TenantBillingConfig();
        config.setTenantId(TENANT);
        config.setBillingMode(mode);
        billingParamService.saveTenantConfig(config);
        clearInvocations(billingNotifyService);
    }

    @Test
    @DisplayName("PERIOD/NONE 销售与退货均不扣退件数、不触发余额提醒；ITEM 保持原行为")
    void nonItemModesSkipSaleBillingAndReturnCredit() throws Exception {
        String token = login();
        billingService.charge(TENANT, "renewal-test:init", "recharge_manual", "INIT-RENEW", 100, "tester", "初始化");

        for (String mode : new String[]{"PERIOD", "NONE"}) {
            changeMode(mode);
            JsonNode created = submit(token, "req-renewal-" + mode);
            assertEquals(200, created.at("/code").asInt(), created.toString());
            long orderId = created.at("/data/orderId").asLong();
            assertEquals(100, billingService.balance(TENANT), mode + " 销售不扣件");
            verify(billingNotifyService, never()).notifyLowBalanceAfterCommit(TENANT);

            long orderItemId = firstItemId(token, orderId);
            var itemRow = jdbcTemplate.queryForMap(
                "select tenant_id, qty, returned_qty from sale_order_item where id=?", orderItemId);
            MvcResult returnResult = mockMvc.perform(post("/store-api/sale/return")
                    .headers(auth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"requestId\":\"req-renewal-return-" + mode + "\",\"orderId\":" + orderId
                        + ",\"type\":\"partial\",\"items\":[{\"orderItemId\":"
                        + orderItemId + ",\"qty\":1}]}"))
                .andExpect(status().isOk()).andReturn();
            JsonNode returned = objectMapper.readTree(returnResult.getResponse().getContentAsString(StandardCharsets.UTF_8));
            assertEquals(200, returned.at("/code").asInt(),
                mode + " 退货应成功，item=" + itemRow + ", response=" + returned);
            assertEquals(100, billingService.balance(TENANT), mode + " 退货不返件");
        }

        changeMode("ITEM");
        JsonNode itemCreated = submit(token, "req-renewal-item");
        assertEquals(200, itemCreated.at("/code").asInt(), itemCreated.toString());
        assertEquals(98, billingService.balance(TENANT), "ITEM 仍按销售扣件");
    }

    @Test
    @DisplayName("线下续费写记录并恢复 EXPIRED，但不自动恢复 MANUAL")
    void offlineRenewalRestoresOnlyExpiredTenant() {
        LocalDateTime oldExpiry = LocalDateTime.now().minusDays(2);
        jdbcTemplate.update("update sys_tenant set expire_time=?, status='1' where tenant_id=?",
            Timestamp.valueOf(oldExpiry), TENANT);
        jdbcTemplate.update("insert into tenant_billing_config (tenant_id,billing_mode,trial_used,disabled_reason,create_time,update_time) "
                + "values (?, 'PERIOD', '1', 'EXPIRED', now(), now())", TENANT);

        RenewCommand expiredCommand = new RenewCommand();
        expiredCommand.setTenantId(TENANT);
        expiredCommand.setChangeType("OFFLINE");
        expiredCommand.setMonths(1);
        expiredCommand.setAmountFen(3000);
        expiredCommand.setPayChannel("OFFLINE_BANK");
        expiredCommand.setOperator("platform");
        expiredCommand.setRestoreStatus(true);
        TenantRenewalRecord expiredRecord = renewalService.renew(expiredCommand);

        assertEquals(1, expiredRecord.getMonths());
        assertTrue(expiredRecord.getNewExpireTime().isAfter(LocalDateTime.now().plusDays(25)));
        assertEquals("0", jdbcTemplate.queryForObject(
            "select status from sys_tenant where tenant_id=?", String.class, TENANT));
        assertNull(subscriptionService.get(TENANT).disabledReason());

        jdbcTemplate.update("update sys_tenant set status='1' where tenant_id=?", TENANT);
        jdbcTemplate.update("update tenant_billing_config set disabled_reason='MANUAL' where tenant_id=?", TENANT);
        RenewCommand manualCommand = new RenewCommand();
        manualCommand.setTenantId(TENANT);
        manualCommand.setChangeType("OFFLINE");
        manualCommand.setMonths(12);
        manualCommand.setOperator("platform");
        manualCommand.setRestoreStatus(true);
        renewalService.renew(manualCommand);

        assertEquals("1", jdbcTemplate.queryForObject(
            "select status from sys_tenant where tenant_id=?", String.class, TENANT));
        assertEquals("MANUAL", subscriptionService.get(TENANT).disabledReason());

        manualCommand.setRestoreManual(true);
        renewalService.renew(manualCommand);
        assertEquals("0", jdbcTemplate.queryForObject(
            "select status from sys_tenant where tenant_id=?", String.class, TENANT),
            "明确勾选后才恢复人工停用企业");
        assertNull(subscriptionService.get(TENANT).disabledReason());
    }

    @Test
    @DisplayName("续费可变更计费方式；选择不调整期限时保留原到期时间")
    void offlineRenewalCanChangeBillingModeWithoutChangingExpiry() {
        changeMode("ITEM");
        LocalDateTime oldExpiry = LocalDateTime.now().plusDays(30).withNano(0);
        jdbcTemplate.update("update sys_tenant set expire_time=? where tenant_id=?",
            Timestamp.valueOf(oldExpiry), TENANT);

        RenewCommand command = new RenewCommand();
        command.setTenantId(TENANT);
        command.setChangeType("OFFLINE");
        command.setBillingMode("PERIOD");
        command.setAdjustExpiry(false);
        command.setMonths(0);
        command.setOperator("platform");
        command.setRemark("商务调整");

        TenantRenewalRecord record = renewalService.renew(command);

        assertEquals("PERIOD", subscriptionService.get(TENANT).billingMode());
        assertEquals(oldExpiry, record.getPreviousExpireTime());
        assertEquals(oldExpiry, record.getNewExpireTime());
        assertEquals(oldExpiry.toLocalDate(), jdbcTemplate.queryForObject(
            "select expire_time from sys_tenant where tenant_id=?", Timestamp.class, TENANT)
            .toLocalDateTime().toLocalDate());
        assertTrue(record.getRemark().contains("ITEM->PERIOD"));

        jdbcTemplate.update("delete from tenant_account where tenant_id=?", TENANT);
        RenewCommand backToItem = new RenewCommand();
        backToItem.setTenantId(TENANT);
        backToItem.setBillingMode("ITEM");
        backToItem.setAdjustExpiry(false);
        backToItem.setOperator("platform");
        renewalService.renew(backToItem);

        assertEquals("ITEM", subscriptionService.get(TENANT).billingMode());
        assertEquals(1, jdbcTemplate.queryForObject(
            "select count(*) from tenant_account where tenant_id=?", Integer.class, TENANT));
    }
}
