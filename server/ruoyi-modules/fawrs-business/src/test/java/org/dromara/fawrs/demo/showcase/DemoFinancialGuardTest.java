package org.dromara.fawrs.demo.showcase;

import org.dromara.common.core.exception.ServiceException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class DemoFinancialGuardTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Test
    void blocksResetWhenRealClaimPaymentIsProcessingOrSuccessful() {
        when(jdbcTemplate.queryForObject(contains("from qrcode_payment_order"), eq(Integer.class))).thenReturn(1);
        DemoFinancialGuard guard = new DemoFinancialGuard(jdbcTemplate);

        ServiceException error = assertThrows(ServiceException.class, guard::assertClear);
        assertTrue(error.getMessage().contains("qrcode_payment_order"));
    }

    @Test
    void allowsResetWhenOnlyMockPaymentsExist() {
        when(jdbcTemplate.queryForObject(contains("from qrcode_payment_order"), eq(Integer.class))).thenReturn(0);
        when(jdbcTemplate.queryForObject(contains("from staff_payout_order"), eq(Integer.class))).thenReturn(0);
        when(jdbcTemplate.queryForObject(contains("from qrcode_claim_log"), eq(Integer.class))).thenReturn(0);
        DemoFinancialGuard guard = new DemoFinancialGuard(jdbcTemplate);

        assertDoesNotThrow(guard::assertClear);
    }

    @Test
    void claimLogProtectionUsesStoredSuccessStatusCode() {
        when(jdbcTemplate.queryForObject(contains("from qrcode_payment_order"), eq(Integer.class))).thenReturn(0);
        when(jdbcTemplate.queryForObject(contains("from staff_payout_order"), eq(Integer.class))).thenReturn(0);
        when(jdbcTemplate.queryForObject(contains("from qrcode_claim_log"), eq(Integer.class))).thenReturn(0);
        DemoFinancialGuard guard = new DemoFinancialGuard(jdbcTemplate);

        guard.assertClear();

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate, times(3)).queryForObject(sql.capture(), eq(Integer.class));
        String claimSql = sql.getAllValues().get(2);
        assertTrue(claimSql.contains("status = '0'"), "领取日志成功状态必须使用数据库存储值 0：" + claimSql);
    }
}
