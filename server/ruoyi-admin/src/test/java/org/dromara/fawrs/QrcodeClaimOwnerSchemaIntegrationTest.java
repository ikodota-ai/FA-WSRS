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
class QrcodeClaimOwnerSchemaIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void v35ClaimOwnerWecomAndAuditColumnsExist() {
        assertEquals(4, columnCount("qrcode_unique_code",
            "claim_salesperson_id", "claim_owner_source",
            "claim_owner_assigned_by", "claim_owner_assigned_time"));
        assertEquals(2, columnCount("salesperson", "wecom_userid", "wecom_qr_url"));
        assertEquals(1, columnCount("store", "account_salesperson_id"));
        assertEquals(2, columnCount("qrcode_activity", "wecom_staff_check", "mall_mode"));
        assertEquals(2, columnCount("qrcode_claim_log", "claim_salesperson_id", "wecom_staff_result"));
        assertEquals(1, columnCount("qrcode_add_intent", "claim_salesperson_id"));
        assertEquals(4, columnCount("qrcode_wework_customer",
            "unionid_enc", "unionid_hash", "unionid_appid", "unionid_fetch_time"));
        assertEquals(1, columnCount("tenant_wework_config", "open_platform_appid"));

        assertEquals(1, jdbcTemplate.queryForObject(
            "select count(*) from information_schema.tables where table_schema=database() "
                + "and table_name='qrcode_claim_owner_log'", Integer.class));
        assertEquals("OFF", jdbcTemplate.queryForObject(
            "select column_default from information_schema.columns "
                + "where table_schema=database() and table_name='qrcode_activity' "
                + "and column_name='mall_mode'", String.class));
        assertEquals("901304", jdbcTemplate.queryForObject(
            "select cast(menu_id as char) from sys_menu where menu_id=901304", String.class));
        assertEquals("fawrs:qrcode:claimOwner:edit", jdbcTemplate.queryForObject(
            "select perms from sys_menu where menu_id=901304", String.class));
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
