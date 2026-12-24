package org.dromara.fawrs;

import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.gateway.RedpackResult;
import org.dromara.fawrs.qrcode.gateway.RedpackService;
import org.dromara.fawrs.qrcode.gateway.RedpackStatus;
import org.dromara.fawrs.qrcode.service.QrcodePaymentReconciliationJob;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-qrreport-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-qrreport-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class QrcodePaymentReconciliationIntegrationTest {

    private static final String TENANT_A = "100001";
    private static final String BILL_NO = "1600000001202612060000000001";

    @Autowired
    private QrcodePaymentReconciliationJob reconciliationJob;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private RedpackService redpackService;

    @Test
    void reconciliationUsesOriginalBillNoAndNeverCreatesReplacementOrder() {
        seedPaymentFixture(QrcodePaymentOrder.STATUS_UNKNOWN);
        when(redpackService.query(any())).thenReturn(
            new RedpackResult(RedpackStatus.SUCCESS, "WX-DETAIL-001", null, null));

        reconciliationJob.runOnce();
        reconciliationJob.runOnce();

        verify(redpackService, times(1)).query(org.mockito.ArgumentMatchers.argThat(command ->
            BILL_NO.equals(command.mchBillNo())));
        assertEquals(1, paymentOrderCount());
        assertEquals(QrcodePaymentOrder.STATUS_SUCCESS, orderStatus());
        assertEquals(1, queryCount());
        assertEquals("2", codeStatus());
        assertEquals(100, budgetUsed());
    }

    @Test
    void explicitFailureReleasesBudgetAndCodeLock() {
        seedPaymentFixture(QrcodePaymentOrder.STATUS_UNKNOWN);
        when(redpackService.query(any())).thenReturn(
            new RedpackResult(RedpackStatus.FAILED, null, "NOTENOUGH", "余额不足"));

        reconciliationJob.runOnce();

        assertEquals(QrcodePaymentOrder.STATUS_FAILED, orderStatus());
        assertEquals("NOTENOUGH", jdbcTemplate.queryForObject(
            "select fail_code from qrcode_payment_order where mch_billno = ?", String.class, BILL_NO));
        assertEquals(0, budgetUsed());
        assertEquals("1", codeStatus());
        assertEquals(1, jdbcTemplate.queryForObject(
            "select count(*) from qrcode_unique_code where id = 910001 and claim_inflight_no is null",
            Integer.class));
    }

    @Test
    void queryTransportFailureStaysUnknownAndBacksOff() {
        seedPaymentFixture(QrcodePaymentOrder.STATUS_UNKNOWN);
        when(redpackService.query(any())).thenThrow(new IllegalStateException("timeout"));

        reconciliationJob.runOnce();
        LocalDateTime nextQuery = jdbcTemplate.queryForObject(
            "select next_query_time from qrcode_payment_order where mch_billno = ?",
            LocalDateTime.class, BILL_NO);
        assertNotNull(nextQuery);
        assertTrue(nextQuery.isAfter(LocalDateTime.now().plusSeconds(30)));

        reconciliationJob.runOnce();

        verify(redpackService, times(1)).query(any());
        assertEquals(QrcodePaymentOrder.STATUS_UNKNOWN, orderStatus());
        assertEquals(1, queryCount());
    }

    @Test
    void pendingConfirmationKeepsCodeLockAndBudgetAndStoresPackage() {
        seedPaymentFixture(QrcodePaymentOrder.STATUS_UNKNOWN);
        when(redpackService.query(any())).thenReturn(new RedpackResult(RedpackStatus.PENDING,
            "WX-PENDING-001", null, null, "WAIT_USER_CONFIRM", "package-value", null));

        reconciliationJob.runOnce();

        QrcodePaymentOrder order = jdbcTemplate.queryForObject(
            "select * from qrcode_payment_order where mch_billno = ?",
            (rs, rowNum) -> {
                QrcodePaymentOrder item = new QrcodePaymentOrder();
                item.setStatus(rs.getString("status"));
                item.setChannelStatus(rs.getString("channel_status"));
                item.setPackageInfo(rs.getString("package_info"));
                return item;
            }, BILL_NO);
        assertEquals(QrcodePaymentOrder.STATUS_PROCESSING, order.getStatus());
        assertEquals("WAIT_USER_CONFIRM", order.getChannelStatus());
        assertEquals("package-value", order.getPackageInfo());
        assertEquals("1", codeStatus());
        assertEquals(BILL_NO, jdbcTemplate.queryForObject(
            "select claim_inflight_no from qrcode_unique_code where id = 910001", String.class));
        assertEquals(100, budgetUsed());
    }

    @Test
    void successAndFailedOrdersAreNeverQueriedByJob() {
        seedPaymentFixture(QrcodePaymentOrder.STATUS_SUCCESS);
        reconciliationJob.runOnce();

        verify(redpackService, never()).query(any());
        assertEquals(QrcodePaymentOrder.STATUS_SUCCESS, orderStatus());
    }

    private void seedPaymentFixture(String status) {
        jdbcTemplate.update("insert into qrcode_activity (id, tenant_id, name, status, claim_start_time, "
            + "claim_end_time, reward_rule, per_user_limit, budget_limit_fen, budget_used_fen, create_time) "
            + "values (900001, ?, '对账测试活动', '1', ?, ?, '{\"type\":\"fixed\",\"amountFen\":100}', "
            + "1, 0, 100, now())", TENANT_A, LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(1));
        jdbcTemplate.update("insert into qrcode_unique_code (id, tenant_id, unique_value, barcode, seq_num, "
            + "seq_len, activity_id, batch_id, status, claim_inflight_no, create_time, update_time) "
            + "values (910001, ?, 'SY910001', '690000000001', 1, 6, 900001, 900001, '1', ?, now(), now())",
            TENANT_A, BILL_NO);
        jdbcTemplate.update("insert into qrcode_wework_bind (id, tenant_id, code_id, unique_value, "
            + "external_userid, external_userid_hash, create_time) values (910001, ?, 910001, 'SY910001', "
            + "'wm-reconcile-user', repeat('a', 64), now())", TENANT_A);
        jdbcTemplate.update("insert into qrcode_payment_order (tenant_id, code_id, unique_value, activity_id, "
            + "bind_id, user_hash, mch_billno, amount_fen, channel, status, query_count, request_time, "
            + "last_query_time, next_query_time, create_time, update_time) values (?, 910001, 'SY910001', "
            + "900001, 910001, repeat('b', 64), ?, 100, 'wework_redpack', ?, 0, ?, ?, ?, now(), now())",
            TENANT_A, BILL_NO, status, LocalDateTime.now().minusMinutes(10),
            LocalDateTime.now().minusMinutes(2), LocalDateTime.now().minusMinutes(1));
    }

    private int paymentOrderCount() {
        return jdbcTemplate.queryForObject("select count(*) from qrcode_payment_order where code_id = 910001",
            Integer.class);
    }

    private String orderStatus() {
        return jdbcTemplate.queryForObject("select status from qrcode_payment_order where mch_billno = ?",
            String.class, BILL_NO);
    }

    private int queryCount() {
        return jdbcTemplate.queryForObject("select query_count from qrcode_payment_order where mch_billno = ?",
            Integer.class, BILL_NO);
    }

    private String codeStatus() {
        return jdbcTemplate.queryForObject("select status from qrcode_unique_code where id = 910001",
            String.class);
    }

    private int budgetUsed() {
        return jdbcTemplate.queryForObject("select budget_used_fen from qrcode_activity where id = 900001",
            Integer.class);
    }
}
