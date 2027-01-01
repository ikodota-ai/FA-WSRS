package org.dromara.fawrs.demo.showcase;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 演示重置前的真实资金证据保护。
 * mock 演示流水可以重建；真实渠道的成功、处理中或结果未知单据一律阻止自动清理。
 */
@Component
@RequiredArgsConstructor
public class DemoFinancialGuard {

    public static final String TENANT_ID = "990424";

    private static final String INFLIGHT_OR_SUCCESS = "('SUCCESS','PROCESSING','UNKNOWN')";

    private final JdbcTemplate jdbcTemplate;

    public void assertClear() {
        assertNoEvidence("qrcode_payment_order",
            "coalesce(channel,'') <> 'mock' and status in " + INFLIGHT_OR_SUCCESS);
        assertNoEvidence("staff_payout_order",
            "coalesce(channel,'') <> 'mock' and status in " + INFLIGHT_OR_SUCCESS);
        assertNoEvidence("qrcode_claim_log",
            "coalesce(channel,'') <> 'mock' and status = '0' and channel_order_no is not null");
    }

    private void assertNoEvidence(String table, String condition) {
        String sql = "select count(*) from " + table
            + " where tenant_id = '" + TENANT_ID + "' and " + condition;
        Integer count = jdbcTemplate.queryForObject(sql, Integer.class);
        if (count != null && count > 0) {
            throw new ServiceException("检测到真实资金流水（" + table + "，" + count
                + " 笔），已停止演示重置；请先备份并人工处理", 409);
        }
    }
}
