package org.dromara.fawrs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-qrreport-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-qrreport-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class QrcodePaymentSchemaIntegrationTest {

    private static final String CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String TENANT_A = "100001";

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void v29PaymentTablesAndEncryptedConfigColumnsExist() {
        Integer tables = jdbcTemplate.queryForObject(
            "select count(*) from information_schema.tables where table_schema = database() "
                + "and table_name in ('qrcode_add_intent', 'qrcode_payment_order')", Integer.class);
        assertEquals(2, tables, "加微意图和支付单表必须存在");

        Integer codeColumns = columnCount("qrcode_unique_code", "claim_inflight_no", "claim_bind_id");
        assertEquals(2, codeColumns, "溯源码必须有发放锁和本次绑定");

        Integer configColumns = columnCount("tenant_wework_config", "contact_userids", "pay_agent_id",
            "pay_secret_enc", "api_v2_key_enc", "pay_cert_enc", "pay_cert_password_enc");
        assertEquals(6, configColumns, "企微客户联系、支付应用和证书字段必须存在");

        Integer bindColumns = columnCount("qrcode_wework_bind", "intent_id", "external_userid_hash",
            "openid_enc", "openid_error");
        assertEquals(4, bindColumns, "加微意图、用户哈希和 openid 加密字段必须存在");

        Integer uniqueBillNoIndex = jdbcTemplate.queryForObject(
            "select count(*) from information_schema.statistics where table_schema = database() "
                + "and table_name = 'qrcode_payment_order' and index_name = 'uk_qpo_mch_billno' "
                + "and non_unique = 0", Integer.class);
        assertEquals(1, uniqueBillNoIndex, "商户单号必须唯一");
    }

    @Test
    void paymentSecretsNeverReturnedInMaskedView() throws Exception {
        String token = login();
        MvcResult result = mockMvc.perform(get("/fawrs/wework-config")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + token))
            .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, root.get("code").asInt(), root.toString());
        JsonNode data = root.get("data");
        assertTrue(data.path("apiV2Key").isMissingNode(), root.toString());
        assertTrue(data.path("paySecret").isMissingNode(), root.toString());
        assertTrue(data.path("payCertEnc").isMissingNode(), root.toString());
        assertTrue(data.path("corpSecret").isMissingNode(), root.toString());
        assertTrue(data.path("apiV3Key").isMissingNode(), root.toString());
        assertTrue(data.path("hasApiV2Key").isBoolean(), root.toString());
        assertTrue(data.path("hasPayCert").isBoolean(), root.toString());
        assertTrue(data.path("redpackReady").isBoolean(), root.toString());
        assertTrue(data.path("contactReady").isBoolean(), root.toString());
        assertTrue(data.path("missingRedpackFields").isArray(), root.toString());
    }

    private Integer columnCount(String table, String... columns) {
        String placeholders = String.join(",", java.util.Collections.nCopies(columns.length, "?"));
        return jdbcTemplate.queryForObject(
            "select count(*) from information_schema.columns where table_schema = database() "
                + "and table_name = ? and column_name in (" + placeholders + ")",
            Integer.class, concatArgs(table, columns));
    }

    private Object[] concatArgs(String table, String[] columns) {
        Object[] args = new Object[columns.length + 1];
        args[0] = table;
        System.arraycopy(columns, 0, args, 1, columns.length);
        return args;
    }

    private String login() throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                .header("clientid", CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"tenantId\":\"" + TENANT_A + "\",\"username\":\"csa\""
                    + ",\"password\":\"123456\",\"clientId\":\"" + CLIENT_ID + "\",\"grantType\":\"password\"}")
                    .getBytes(StandardCharsets.UTF_8)))
            .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, root.get("code").asInt(), "登录失败：" + root);
        return root.at("/data/access_token").asText();
    }
}
