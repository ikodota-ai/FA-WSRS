package org.dromara.fawrs;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@ActiveProfiles("test")
@Tag("dev")
class QrcodeCustomerIdentitySchemaTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void v33CustomerReturnAndAuditColumnsExist() {
        assertEquals(1, jdbcTemplate.queryForObject(
            "select count(*) from information_schema.tables where table_schema=database() "
                + "and table_name='qrcode_wework_customer'", Integer.class));
        assertEquals(8, columnCount("qrcode_unique_code",
            "report_merchant_id", "report_store_id", "report_operator_type",
            "report_operator_id", "report_operator_name", "return_flag",
            "return_time", "return_order_no"));
        assertEquals(3, columnCount("qrcode_claim_log",
            "bind_id", "customer_id", "external_userid_hash"));
    }

    private Integer columnCount(String table, String... columns) {
        String placeholders = String.join(",", Collections.nCopies(columns.length, "?"));
        return jdbcTemplate.queryForObject(
            "select count(*) from information_schema.columns where table_schema=database() "
                + "and table_name=? and column_name in (" + placeholders + ")",
            Integer.class, concatArgs(table, columns));
    }

    private Object[] concatArgs(String table, String[] columns) {
        Object[] args = new Object[columns.length + 1];
        args[0] = table;
        System.arraycopy(columns, 0, args, 1, columns.length);
        return args;
    }
}
