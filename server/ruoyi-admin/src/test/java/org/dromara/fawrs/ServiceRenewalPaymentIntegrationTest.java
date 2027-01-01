package org.dromara.fawrs;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.billing.domain.PayOrder;
import org.dromara.fawrs.billing.service.RechargeService;
import org.dromara.fawrs.integration.pay.PayService;
import org.dromara.fawrs.subscription.ServiceRenewalOrderService;
import org.dromara.fawrs.subscription.domain.TenantServicePlan;
import org.dromara.fawrs.subscription.mapper.TenantServicePlanMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class ServiceRenewalPaymentIntegrationTest {

    private static final String TENANT = "100001";

    @Autowired
    private ServiceRenewalOrderService renewalOrderService;
    @Autowired
    private RechargeService rechargeService;
    @Autowired
    private TenantServicePlanMapper planMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private PayService payService;

    private long createPlan(int months, String price) {
        TenantServicePlan plan = new TenantServicePlan();
        plan.setName(months + "个月");
        plan.setMonths(months);
        plan.setPrice(new BigDecimal(price));
        plan.setSort(1);
        plan.setStatus("0");
        plan.setCreateTime(LocalDateTime.now());
        plan.setUpdateTime(LocalDateTime.now());
        planMapper.insert(plan);
        return plan.getId();
    }

    private void markExpired(String reason) {
        jdbcTemplate.update("update sys_tenant set expire_time=?, status='1' where tenant_id=?",
            Timestamp.valueOf(LocalDateTime.now().minusDays(2)), TENANT);
        jdbcTemplate.update("insert into tenant_billing_config "
                + "(tenant_id,billing_mode,trial_used,disabled_reason,create_time,update_time) "
                + "values (?,'PERIOD','1',?,now(),now())",
            TENANT, reason);
    }

    private long renewalCount() {
        return jdbcTemplate.queryForObject(
            "select count(*) from tenant_renewal_record where tenant_id=? and change_type='WECHAT'",
            Long.class, TENANT);
    }

    @Test
    @DisplayName("在线续费按服务端价格下单，重复回调只延长一次，金额不符拒绝")
    void paidServiceOrderIsIdempotentAndAmountChecked() {
        when(payService.createRechargeOrder(anyString(), anyString(), any(), anyString(), any()))
            .thenReturn("weixin://wxpay/test");
        long planId = createPlan(12, "199.00");
        markExpired("EXPIRED");

        PayOrder order = renewalOrderService.createOrder(TENANT, planId);
        assertEquals("SERVICE_RENEW", order.getOrderType());
        assertEquals(19900, order.getAmount());
        assertEquals(12, order.getServiceMonths());

        rechargeService.creditPaid(order.getOrderNo(), "TX-SERVICE-1", 19900);
        Timestamp firstExpiry = jdbcTemplate.queryForObject(
            "select expire_time from sys_tenant where tenant_id=?", Timestamp.class, TENANT);
        assertEquals(1L, renewalCount());
        assertEquals("0", jdbcTemplate.queryForObject(
            "select status from sys_tenant where tenant_id=?", String.class, TENANT));

        rechargeService.creditPaid(order.getOrderNo(), "TX-SERVICE-1", 19900);
        assertEquals(1L, renewalCount());
        assertEquals(firstExpiry, jdbcTemplate.queryForObject(
            "select expire_time from sys_tenant where tenant_id=?", Timestamp.class, TENANT));

        PayOrder mismatch = renewalOrderService.createOrder(TENANT, planId);
        ServiceException ex = assertThrows(ServiceException.class,
            () -> rechargeService.creditPaid(mismatch.getOrderNo(), "TX-SERVICE-2", 1));
        assertTrue(ex.getMessage().contains("金额不符"));
        assertEquals("pending", jdbcTemplate.queryForObject(
            "select status from pay_order where order_no=?", String.class, mismatch.getOrderNo()));
    }

    @Test
    @DisplayName("人工停用企业支付后续期但不自动恢复")
    void paidOrderDoesNotRestoreManualDisabledTenant() {
        when(payService.createRechargeOrder(anyString(), anyString(), any(), anyString(), any()))
            .thenReturn("weixin://wxpay/test");
        long planId = createPlan(1, "19.00");
        markExpired("MANUAL");

        PayOrder order = renewalOrderService.createOrder(TENANT, planId);
        rechargeService.creditPaid(order.getOrderNo(), "TX-SERVICE-MANUAL", 1900);

        assertEquals(1L, renewalCount());
        assertEquals("1", jdbcTemplate.queryForObject(
            "select status from sys_tenant where tenant_id=?", String.class, TENANT));
        assertEquals("MANUAL", jdbcTemplate.queryForObject(
            "select disabled_reason from tenant_billing_config where tenant_id=?", String.class, TENANT));
    }
}
