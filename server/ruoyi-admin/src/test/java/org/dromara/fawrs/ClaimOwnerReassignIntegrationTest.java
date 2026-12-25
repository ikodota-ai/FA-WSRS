package org.dromara.fawrs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-qrreport-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-qrreport-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class ClaimOwnerReassignIntegrationTest {

    private static final String CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void ensureClaimOwnerPermission() {
        jdbcTemplate.update("insert into sys_role_menu (role_id, menu_id) "
            + "select 900001, 901304 from dual where not exists "
            + "(select 1 from sys_role_menu where role_id = 900001 and menu_id = 901304)");
    }

    @Test
    void reassignByCodeIdsWritesSnapshotAndAuditForEveryCode() throws Exception {
        seedTwoCodes();
        jdbcTemplate.update("insert into salesperson (id, tenant_id, store_id, name, status, create_time) "
            + "values (900002, '100001', 900001, '李小明', '0', now())");
        String token = login();

        JsonNode response = postBatch(token, "{\"codeIds\":[910101,910102],"
            + "\"claimSalespersonId\":900002,\"reason\":\"店长离职，改由李小明负责\"}");

        assertEquals(200, response.get("code").asInt(), response.toString());
        assertEquals(2, response.get("data").asInt(), response.toString());
        assertEquals(2, ownerCount(900002L));
        assertEquals(2, jdbcTemplate.queryForObject(
            "select count(*) from qrcode_claim_owner_log where new_salesperson_id=900002 "
                + "and change_reason='店长离职，改由李小明负责'", Integer.class));
    }

    @Test
    void anyExistingPaymentOrderRejectsWholeBatchWithoutAudit() throws Exception {
        seedTwoCodes();
        jdbcTemplate.update("insert into salesperson (id, tenant_id, store_id, name, status, create_time) "
            + "values (900002, '100001', 900001, '李小明', '0', now())");
        jdbcTemplate.update("insert into qrcode_payment_order (id, tenant_id, code_id, unique_value, "
            + "activity_id, bind_id, user_hash, mch_billno, amount_fen, channel, status, query_count, "
            + "create_time, update_time) values (920101, '100001', 910102, 'SY910102', 900001, 900001, "
            + "repeat('a',64), 'MCH-V35-001', 100, 'mock', 'FAILED', 0, now(), now())");
        String token = login();

        JsonNode response = postBatch(token, "{\"codeIds\":[910101,910102],"
            + "\"claimSalespersonId\":900002,\"reason\":\"不应成功\"}");

        assertEquals(500, response.get("code").asInt(), response.toString());
        assertEquals(2, ownerCount(900001L));
        assertEquals(0, jdbcTemplate.queryForObject(
            "select count(*) from qrcode_claim_owner_log", Integer.class));
    }

    @Test
    void missingCodeIdRejectsWholeBatchWithoutAudit() throws Exception {
        seedTwoCodes();
        jdbcTemplate.update("insert into salesperson (id, tenant_id, store_id, name, status, create_time) "
            + "values (900002, '100001', 900001, '李小明', '0', now())");
        String token = login();

        JsonNode response = postBatch(token, "{\"codeIds\":[910101,999999],"
            + "\"claimSalespersonId\":900002,\"reason\":\"包含不存在的码\"}");

        assertEquals(500, response.get("code").asInt(), response.toString());
        assertEquals(2, ownerCount(900001L));
        assertEquals(0, jdbcTemplate.queryForObject(
            "select count(*) from qrcode_claim_owner_log", Integer.class));
    }

    @Test
    void genericStoreSaveCannotChangeClaimOwnerDefault() throws Exception {
        jdbcTemplate.update("update store set account_salesperson_id=900001 where id=900001");
        String token = login();

        MvcResult result = mockMvc.perform(put("/fawrs/org/store")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"id\":900001,\"merchantId\":900001,\"code\":\"S001\","
                    + "\"name\":\"测试门店A1\",\"province\":\"浙江省\",\"city\":\"杭州市\","
                    + "\"accountSalespersonId\":900002}").getBytes(StandardCharsets.UTF_8)))
            .andReturn();
        JsonNode response = objectMapper.readTree(
            result.getResponse().getContentAsString(StandardCharsets.UTF_8));

        assertEquals(200, response.get("code").asInt(), response.toString());
        assertEquals(900001L, jdbcTemplate.queryForObject(
            "select account_salesperson_id from store where id=900001", Long.class));
    }

    @Test
    void newStoreIgnoresPostedClaimOwnerBeforeDefaultStaffExists() throws Exception {
        String token = login();

        MvcResult result = mockMvc.perform(post("/fawrs/org/store")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"merchantId\":900001,\"code\":\"S910\",\"name\":\"新店\","
                    + "\"province\":\"浙江省\",\"city\":\"杭州市\",\"rawPassword\":\"123456\","
                    + "\"accountSalespersonId\":900001}").getBytes(StandardCharsets.UTF_8)))
            .andReturn();
        JsonNode response = objectMapper.readTree(
            result.getResponse().getContentAsString(StandardCharsets.UTF_8));

        assertEquals(200, response.get("code").asInt(), response.toString());
        assertEquals(0, jdbcTemplate.queryForObject(
            "select count(*) from store where code='S910' and account_salesperson_id is not null",
            Integer.class));
    }

    @Test
    void reportOrderNoSelectsCodesAndOtherStoreEmployeeIsRejected() throws Exception {
        seedTwoCodes();
        jdbcTemplate.update("insert into salesperson (id, tenant_id, store_id, name, status, create_time) "
            + "values (900002, '100001', 900002, '外店员工', '0', now())");
        String token = login();

        JsonNode response = postBatch(token, "{\"reportOrderNo\":\"SO-V35-001\","
            + "\"claimSalespersonId\":900002,\"reason\":\"跨店改派\"}");

        assertEquals(500, response.get("code").asInt(), response.toString());
        assertEquals(2, ownerCount(900001L));
    }

    private int ownerCount(Long ownerId) {
        return jdbcTemplate.queryForObject(
            "select count(*) from qrcode_unique_code where id in (910101,910102) "
                + "and claim_salesperson_id=?", Integer.class, ownerId);
    }

    private void seedTwoCodes() {
        jdbcTemplate.update("insert into qrcode_unique_code (id, tenant_id, unique_value, barcode, "
            + "seq_num, seq_len, activity_id, batch_id, status, report_order_no, report_merchant_id, "
            + "report_store_id, report_operator_type, claim_salesperson_id, claim_owner_source, "
            + "create_time) values "
            + "(910101,'100001','SY910101','690000000001',1,6,900001,900001,'1','SO-V35-001',900001,"
            + "900001,'staff',900001,'SELF',now()), "
            + "(910102,'100001','SY910102','690000000001',2,6,900001,900001,'1','SO-V35-001',900001,"
            + "900001,'staff',900001,'SELF',now())");
    }

    private JsonNode postBatch(String token, String body) throws Exception {
        MvcResult result = mockMvc.perform(post("/fawrs/qrcode/record/claim-owner/batch")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.getBytes(StandardCharsets.UTF_8)))
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String login() throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                .header("clientid", CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"tenantId\":\"100001\",\"username\":\"csa\",\"password\":\"123456\","
                    + "\"clientId\":\"" + CLIENT_ID + "\",\"grantType\":\"password\"}")
                    .getBytes(StandardCharsets.UTF_8)))
            .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, root.get("code").asInt(), "登录失败：" + root);
        return root.at("/data/access_token").asText();
    }
}
