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
class QrcodeWxTransferSchemaTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void v34TransferTablesAndColumnsExist() {
        assertEquals(2, jdbcTemplate.queryForObject(
            "select count(*) from information_schema.tables where table_schema=database() "
                + "and table_name in ('qrcode_transfer_auth','qrcode_payment_event')", Integer.class));
        assertEquals(9, columnCount("tenant_wework_config", "transfer_mode", "transfer_appid",
            "transfer_scene_id", "transfer_scene_report", "merchant_private_key_enc",
            "merchant_cert_serial", "wechatpay_public_key_id", "wechatpay_public_key_enc",
            "transfer_single_max_fen"));
        assertEquals(7, columnCount("qrcode_payment_order", "mch_id", "appid", "transfer_mode",
            "channel_status", "package_info", "customer_id", "authorization_id"));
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
