package org.dromara.fawrs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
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

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
class QrcodeRecordIntegrationTest {

    private static final String CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String TENANT_A = "100001";
    private static final String PASSWORD_HASH = "$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void codePageAndDetailRespectMerchantAndStoreScope() throws Exception {
        seedRecordFixture(false);
        String adminToken = login(TENANT_A, "csa");

        JsonNode all = getJson(adminToken, "/fawrs/qrcode/record/code/page?pageNum=1&pageSize=50");
        assertEquals(200, all.get("code").asInt(), all.toString());
        assertEquals(2, all.at("/total").asInt(), all.toString());

        seedScopedUser();
        String scopedToken = login(TENANT_A, "itrecord");
        JsonNode storeOnly = getJson(scopedToken, "/fawrs/qrcode/record/code/page?pageNum=1&pageSize=50");
        assertEquals(200, storeOnly.get("code").asInt(), storeOnly.toString());
        assertEquals(1, storeOnly.at("/total").asInt(), storeOnly.toString());
        for (JsonNode row : storeOnly.at("/rows")) {
            assertEquals(900001L, row.at("/storeId").asLong(), storeOnly.toString());
        }

        JsonNode forbidden = getJson(scopedToken, "/fawrs/qrcode/record/code/910002");
        assertEquals(403, forbidden.get("code").asInt(), forbidden.toString());
    }

    @Test
    void codePageIncludesUnreportedCodesWithoutSaleLinks() throws Exception {
        seedRecordFixture(false);
        jdbcTemplate.update("delete from sale_order_qrcode");
        jdbcTemplate.update("update qrcode_unique_code set report_order_no = null, status = '0'");
        String token = login(TENANT_A, "csa");

        JsonNode response = getJson(token, "/fawrs/qrcode/record/code/page?pageNum=1&pageSize=50");

        assertEquals(200, response.get("code").asInt(), response.toString());
        assertEquals(2, response.at("/total").asInt(), response.toString());
        assertEquals("SY910002", response.at("/rows/0/traceCode").asText(), response.toString());
        assertEquals("SY910001", response.at("/rows/1/traceCode").asText(), response.toString());
    }

    @Test
    void codeKindSeparatesTraceAndItemViewsAndItemExport() throws Exception {
        seedRecordFixture(false);
        insertItemCode(910011, null, "690000000001-0011", 11L);
        insertItemCode(910012, "SY910012", "690000000001-0012", 12L);
        String token = login(TENANT_A, "csa");

        JsonNode defaultTrace = getJson(token, "/fawrs/qrcode/record/code/page?pageNum=1&pageSize=50");
        assertEquals(200, defaultTrace.get("code").asInt(), defaultTrace.toString());
        assertEquals(3, defaultTrace.at("/total").asInt(), "默认只展示有溯源码的记录");

        JsonNode itemPage = getJson(token,
            "/fawrs/qrcode/record/code/page?pageNum=1&pageSize=50&codeKind=ITEM&keyword=690000000001-0012");
        assertEquals(200, itemPage.get("code").asInt(), itemPage.toString());
        assertEquals(1, itemPage.at("/total").asInt(), itemPage.toString());
        assertEquals("SY910012", itemPage.at("/rows/0/traceCode").asText(), itemPage.toString());
        assertEquals("690000000001-0012", itemPage.at("/rows/0/itemCode").asText(), itemPage.toString());

        ExcelTable itemExport = exportSheet(token, "/fawrs/qrcode/record/code/export?codeKind=ITEM",
            List.of("溯源码", "单件码", "厂家条码"));
        assertEquals(2, itemExport.rows().size(), itemExport.toString());
        assertTrue(itemExport.rows().stream().anyMatch(row -> row.contains("690000000001-0011")));
        assertTrue(itemExport.rows().stream().anyMatch(row -> row.contains("690000000001-0012")));
    }

    @Test
    void codeDetailContainsSkuSnapshotReportAndTimeline() throws Exception {
        seedRecordFixture(false);
        String token = login(TENANT_A, "csa");

        JsonNode response = getJson(token, "/fawrs/qrcode/record/code/910001");
        assertEquals(200, response.get("code").asInt(), response.toString());
        JsonNode data = response.at("/data");
        assertEquals("SY910001", data.at("/code/traceCode").asText(), response.toString());
        assertEquals("KX001", data.at("/product/productCode").asText(), response.toString());
        assertEquals("黑色", data.at("/product/colorName").asText(), response.toString());
        assertEquals("40码", data.at("/product/sizeName").asText(), response.toString());
        assertEquals("测试商家A1", data.at("/merchant/name").asText(), response.toString());
        assertEquals("测试门店A1", data.at("/store/name").asText(), response.toString());
        assertEquals("SO-RECORD-A1", data.at("/saleOrder/orderNo").asText(), response.toString());
        assertTrue(data.at("/scanLogs").size() >= 1, response.toString());
        assertTrue(containsTimelineEvent(data.at("/timeline"), "reported"), response.toString());
    }

    @Test
    void crossTenantCodeReturnsNotFound() throws Exception {
        seedRecordFixture(true);
        String token = login(TENANT_A, "csa");

        JsonNode response = getJson(token, "/fawrs/qrcode/record/code/910003");
        assertEquals(404, response.get("code").asInt(), response.toString());
    }

    @Test
    void scanAndClaimRecordsFilterAbnormalResultsAndCheckExportPermission() throws Exception {
        seedRecordFixture(false);
        seedAbnormalScanAndClaims();
        String adminToken = login(TENANT_A, "csa");

        JsonNode abnormal = getJson(adminToken,
            "/fawrs/qrcode/record/scan/page?pageNum=1&pageSize=50&result=abnormal");
        assertEquals(200, abnormal.get("code").asInt(), abnormal.toString());
        assertEquals(1, abnormal.at("/total").asInt(), abnormal.toString());
        assertEquals("abnormal", abnormal.at("/rows/0/result").asText(), abnormal.toString());
        assertEquals("已领奖的溯源码不允许重复领奖", abnormal.at("/rows/0/reason").asText(), abnormal.toString());
        assertEquals(910002L, abnormal.at("/rows/0/codeId").asLong(), abnormal.toString());

        JsonNode claims = getJson(adminToken,
            "/fawrs/qrcode/record/claim/page?pageNum=1&pageSize=50&status=0");
        assertEquals(200, claims.get("code").asInt(), claims.toString());
        assertEquals(1, claims.at("/total").asInt(), claims.toString());
        assertEquals("WD-TEST-910001", claims.at("/rows/0/channelOrderNo").asText(), claims.toString());
        assertEquals(100, claims.at("/rows/0/amountFen").asInt(), claims.toString());

        JsonNode invalidScene = getJson(adminToken,
            "/fawrs/qrcode/record/scan/page?pageNum=1&pageSize=50&scene=invalid");
        assertEquals(400, invalidScene.get("code").asInt(), invalidScene.toString());

        seedScopedUser();
        String scopedToken = login(TENANT_A, "itrecord");
        JsonNode scopedAbnormal = getJson(scopedToken,
            "/fawrs/qrcode/record/scan/page?pageNum=1&pageSize=50&result=abnormal");
        assertEquals(200, scopedAbnormal.get("code").asInt(), scopedAbnormal.toString());
        assertEquals(0, scopedAbnormal.at("/total").asInt(), scopedAbnormal.toString());

        JsonNode forbidden = getJson(scopedToken, "/fawrs/qrcode/record/code/export");
        assertEquals(403, forbidden.get("code").asInt(), forbidden.toString());
    }

    @Test
    void recordExportsUseSameFiltersAndContainOperationsColumns() throws Exception {
        seedRecordFixture(false);
        seedAbnormalScanAndClaims();
        String token = login(TENANT_A, "csa");

        ExcelTable codeTable = exportSheet(token,
            "/fawrs/qrcode/record/code/export?merchantId=900001",
            List.of("溯源码", "SKU", "状态", "上报单号", "门店", "领奖金额", "发放单号"));
        assertEquals(1, codeTable.rows().size(), "商家筛选导出只能包含一台码");
        assertEquals("SY910001", codeTable.cell(0, "溯源码"));
        assertEquals("测试门店A1", codeTable.cell(0, "门店"));
        assertEquals("WD-TEST-910001", codeTable.cell(0, "发放单号"));

        ExcelTable scanTable = exportSheet(token,
            "/fawrs/qrcode/record/scan/export?result=abnormal",
            List.of("扫码时间", "场景", "结果", "异常原因", "溯源码", "IP"));
        assertEquals(1, scanTable.rows().size(), "异常扫码导出只能包含异常记录");
        assertEquals("SY910002", scanTable.cell(0, "溯源码"));
        assertEquals("已领奖的溯源码不允许重复领奖", scanTable.cell(0, "异常原因"));

        ExcelTable claimTable = exportSheet(token,
            "/fawrs/qrcode/record/claim/export?status=0",
            List.of("领取时间", "溯源码", "外部联系人", "金额（元）", "通道", "状态", "商户单号", "失败原因"));
        assertEquals(1, claimTable.rows().size(), "成功领取导出只能包含成功记录");
        assertEquals("SY910001", claimTable.cell(0, "溯源码"));
        assertEquals("1.00", claimTable.cell(0, "金额（元）"));
        assertEquals("WD-TEST-910001", claimTable.cell(0, "商户单号"));

        seedScopedUser(true);
        String scopedToken = login(TENANT_A, "itrecord");
        ExcelTable scopedCodeTable = exportSheet(scopedToken,
            "/fawrs/qrcode/record/code/export",
            List.of("溯源码", "SKU", "状态", "上报单号", "门店", "领奖金额", "发放单号"));
        assertEquals(1, scopedCodeTable.rows().size(), "受限子账号导出不得包含授权门店外的码");
        assertEquals("SY910001", scopedCodeTable.cell(0, "溯源码"));
    }

    @Test
    void paymentPageDetailSyncAndExportReuseScopeAndPermissions() throws Exception {
        seedRecordFixture(false);
        seedPaymentOrders(false);
        String adminToken = login(TENANT_A, "csa");

        JsonNode page = getJson(adminToken,
            "/fawrs/qrcode/payment/page?pageNum=1&pageSize=50&status=UNKNOWN");
        assertEquals(200, page.get("code").asInt(), page.toString());
        assertEquals(1, page.at("/total").asInt(), page.toString());
        assertEquals("SY910001", page.at("/rows/0/traceCode").asText(), page.toString());
        assertEquals("结果待确认", page.at("/rows/0/statusText").asText(), page.toString());
        assertEquals("wm-t****0001", page.at("/rows/0/externalUseridMasked").asText(), page.toString());

        JsonNode detail = getJson(adminToken, "/fawrs/qrcode/payment/920001");
        assertEquals(200, detail.get("code").asInt(), detail.toString());
        assertEquals("1600000001202612060000000001", detail.at("/data/mchBillNo").asText(), detail.toString());

        JsonNode codeDetail = getJson(adminToken, "/fawrs/qrcode/record/code/910001");
        assertEquals(1, codeDetail.at("/data/paymentOrders").size(), codeDetail.toString());

        MvcResult syncResult = mockMvc.perform(post("/fawrs/qrcode/payment/920001/sync")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + adminToken))
            .andReturn();
        JsonNode sync = objectMapper.readTree(syncResult.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, sync.get("code").asInt(), sync.toString());
        assertEquals("SUCCESS", sync.at("/data/status").asText(), sync.toString());
        assertEquals(1, jdbcTemplate.queryForObject(
            "select query_count from qrcode_payment_order where id = 920001", Integer.class));

        seedScopedUser();
        String scopedToken = login(TENANT_A, "itrecord");
        JsonNode scopedPage = getJson(scopedToken, "/fawrs/qrcode/payment/page?pageNum=1&pageSize=50");
        assertEquals(200, scopedPage.get("code").asInt(), scopedPage.toString());
        assertEquals(1, scopedPage.at("/total").asInt(), scopedPage.toString());
        assertEquals(920001L, scopedPage.at("/rows/0/id").asLong(), scopedPage.toString());

        JsonNode forbiddenDetail = getJson(scopedToken, "/fawrs/qrcode/payment/920002");
        assertEquals(403, forbiddenDetail.get("code").asInt(), forbiddenDetail.toString());
        MvcResult forbiddenSyncResult = mockMvc.perform(post("/fawrs/qrcode/payment/920001/sync")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + scopedToken))
            .andReturn();
        JsonNode forbiddenSync = objectMapper.readTree(
            forbiddenSyncResult.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(403, forbiddenSync.get("code").asInt(), forbiddenSync.toString());
        JsonNode forbiddenExport = getJson(scopedToken, "/fawrs/qrcode/payment/export");
        assertEquals(403, forbiddenExport.get("code").asInt(), forbiddenExport.toString());

        jdbcTemplate.update("insert into sys_role_menu (role_id, menu_id) values (900901, 901302)");
        String exportToken = login(TENANT_A, "itrecord");
        ExcelTable paymentTable = exportSheet(exportToken, "/fawrs/qrcode/payment/export",
            List.of("溯源码", "活动", "商家", "门店", "脱敏领奖人", "金额（元）", "通道", "发放状态",
                "商户单号", "通道单号", "失败码", "失败原因", "查询次数", "最后查询时间", "创建时间", "成功时间"));
        assertEquals(1, paymentTable.rows().size(), paymentTable.toString());
        assertEquals("SY910001", paymentTable.cell(0, "溯源码"));
        assertEquals("测试商家A1", paymentTable.cell(0, "商家"));
        assertEquals("测试门店A1", paymentTable.cell(0, "门店"));
        assertEquals("1.00", paymentTable.cell(0, "金额（元）"));
        assertEquals("已发放", paymentTable.cell(0, "发放状态"));
    }

    @Test
    void paymentDetailCannotCrossTenant() throws Exception {
        seedRecordFixture(true);
        seedPaymentOrders(true);
        String token = login(TENANT_A, "csa");

        JsonNode page = getJson(token, "/fawrs/qrcode/payment/page?pageNum=1&pageSize=50");
        assertEquals(200, page.get("code").asInt(), page.toString());
        assertEquals(2, page.at("/total").asInt(), page.toString());

        JsonNode crossTenant = getJson(token, "/fawrs/qrcode/payment/920003");
        assertEquals(404, crossTenant.get("code").asInt(), crossTenant.toString());
    }

    @Test
    void fullIdentityUsesIndependentPermissionAndStoreScopeButListsStayMasked() throws Exception {
        seedRecordFixture(false);
        seedAbnormalScanAndClaims();
        seedPaymentOrders(false);
        jdbcTemplate.update("insert into qrcode_wework_customer (id, tenant_id, external_userid, "
            + "external_userid_hash, nickname, remark, contact_userid, relation_status, create_time, update_time) "
            + "values (930001, '100001', 'wm-test-external-0001', repeat('a', 64), '测试顾客', '测试备注', "
            + "'wm-staff-001', 'ADDED', now(), now())");
        jdbcTemplate.update("update qrcode_wework_bind set customer_id = 930001 where id = 910001");
        Long claimId1 = jdbcTemplate.queryForObject(
            "select id from qrcode_claim_log where code_id = 910001 and status = '0' limit 1", Long.class);
        Long claimId2 = jdbcTemplate.queryForObject(
            "select id from qrcode_claim_log where code_id = 910002 and status = '1' limit 1", Long.class);
        jdbcTemplate.update("update qrcode_claim_log set bind_id = 910001, customer_id = 930001 where id = ?",
            claimId1);
        jdbcTemplate.update("insert into sys_role_menu (role_id, menu_id) "
            + "select 900001, 901303 from dual where not exists "
            + "(select 1 from sys_role_menu where role_id = 900001 and menu_id = 901303)");

        String adminToken = login(TENANT_A, "csa");
        JsonNode claimPage = getJson(adminToken,
            "/fawrs/qrcode/record/claim/page?pageNum=1&pageSize=50");
        assertEquals(200, claimPage.get("code").asInt(), claimPage.toString());
        assertTrue(!claimPage.toString().contains("wm-test-external-0001"), claimPage.toString());

        JsonNode claimIdentity = getJson(adminToken,
            "/fawrs/qrcode/record/identity?type=claim&recordId=" + claimId1);
        assertEquals(200, claimIdentity.get("code").asInt(), claimIdentity.toString());
        assertEquals("wm-test-external-0001", claimIdentity.at("/data/externalUserid").asText(),
            claimIdentity.toString());
        assertEquals("测试顾客", claimIdentity.at("/data/nickname").asText(), claimIdentity.toString());

        JsonNode paymentIdentity = getJson(adminToken,
            "/fawrs/qrcode/record/identity?type=payment&recordId=920001");
        assertEquals(200, paymentIdentity.get("code").asInt(), paymentIdentity.toString());
        assertEquals("wm-test-external-0001", paymentIdentity.at("/data/externalUserid").asText(),
            paymentIdentity.toString());

        JsonNode bindIdentity = getJson(adminToken,
            "/fawrs/qrcode/record/identity?type=bind&recordId=910001");
        assertEquals(200, bindIdentity.get("code").asInt(), bindIdentity.toString());
        assertEquals("wm-staff-001", bindIdentity.at("/data/contactUserid").asText(), bindIdentity.toString());

        seedScopedUser();
        String scopedToken = login(TENANT_A, "itrecord");
        JsonNode withoutPermission = getJson(scopedToken,
            "/fawrs/qrcode/record/identity?type=claim&recordId=" + claimId1);
        assertEquals(403, withoutPermission.get("code").asInt(), withoutPermission.toString());

        jdbcTemplate.update("insert into sys_role_menu (role_id, menu_id) values (900901, 901303)");
        String permittedToken = login(TENANT_A, "itrecord");
        JsonNode otherStore = getJson(permittedToken,
            "/fawrs/qrcode/record/identity?type=claim&recordId=" + claimId2);
        assertEquals(403, otherStore.get("code").asInt(), otherStore.toString());
        JsonNode ownStore = getJson(permittedToken,
            "/fawrs/qrcode/record/identity?type=claim&recordId=" + claimId1);
        assertEquals(200, ownStore.get("code").asInt(), ownStore.toString());
    }

    private boolean containsTimelineEvent(JsonNode timeline, String event) {
        for (JsonNode node : timeline) {
            if (event.equals(node.path("event").asText())) {
                return true;
            }
        }
        return false;
    }

    private String login(String tenantId, String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                .header("clientid", CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"tenantId\":\"" + tenantId + "\",\"username\":\"" + username
                    + "\",\"password\":\"123456\",\"clientId\":\"" + CLIENT_ID + "\",\"grantType\":\"password\"}")
                    .getBytes(StandardCharsets.UTF_8)))
            .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, root.get("code").asInt(), "登录失败：" + root);
        return root.at("/data/access_token").asText();
    }

    private JsonNode getJson(String token, String url) throws Exception {
        MvcResult result = performGet(token, url);
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private MvcResult performGet(String token, String url) throws Exception {
        return mockMvc.perform(get(url)
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + token))
            .andReturn();
    }

    private ExcelTable exportSheet(String token, String url, List<String> expectedHeaders) throws Exception {
        MvcResult result = performGet(token, url);
        String contentType = result.getResponse().getContentType();
        assertNotNull(contentType, "导出响应缺少 Content-Type");
        assertTrue(contentType.startsWith(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"), contentType);
        byte[] bytes = result.getResponse().getContentAsByteArray();
        assertTrue(bytes.length > 0, "导出内容为空");
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet sheet = workbook.getSheetAt(0);
            Row header = sheet.getRow(0);
            assertNotNull(header, "导出缺少表头");
            List<String> actualHeaders = new ArrayList<>();
            for (int index = 0; index < header.getLastCellNum(); index++) {
                actualHeaders.add(header.getCell(index).getStringCellValue());
            }
            for (String expected : expectedHeaders) {
                assertTrue(actualHeaders.contains(expected), "缺少导出列：" + expected + "，实际：" + actualHeaders);
            }
            List<List<String>> rows = new ArrayList<>();
            for (int rowIndex = 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
                Row row = sheet.getRow(rowIndex);
                if (row == null) {
                    continue;
                }
                List<String> values = new ArrayList<>();
                for (int column = 0; column < actualHeaders.size(); column++) {
                    values.add(cellText(row, column));
                }
                rows.add(values);
            }
            return new ExcelTable(actualHeaders, rows);
        }
    }

    private String cellText(Row row, int column) {
        if (row.getCell(column) == null) {
            return "";
        }
        return switch (row.getCell(column).getCellType()) {
            case STRING -> row.getCell(column).getStringCellValue();
            case NUMERIC -> java.math.BigDecimal.valueOf(row.getCell(column).getNumericCellValue())
                .setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
            default -> row.getCell(column).toString();
        };
    }

    private record ExcelTable(List<String> headers, List<List<String>> rows) {
        private String cell(int rowIndex, String header) {
            int column = headers.indexOf(header);
            assertTrue(column >= 0, "缺少列：" + header);
            return rows.get(rowIndex).get(column);
        }
    }

    private void seedAbnormalScanAndClaims() {
        jdbcTemplate.update("insert into qrcode_scan_log (tenant_id, code_id, unique_value, scene, result, reason, "
            + "scanner_type, scanner_id, ip, user_agent, create_time) values ('100001', 910002, 'SY910002', "
            + "'claim', 'abnormal', '已领奖的溯源码不允许重复领奖', 'wework', 'wm-test-external-2', "
            + "'127.0.0.1', 'JUnit-Agent', now())");
        jdbcTemplate.update("insert into qrcode_claim_log (tenant_id, code_id, unique_value, activity_id, "
            + "external_userid, amount_fen, channel, channel_order_no, status, fail_reason, success_uk, create_time) "
            + "values ('100001', 910001, 'SY910001', 900001, 'wm-test-external-1', 100, 'mock', "
            + "'WD-TEST-910001', '0', null, 'SY910001', now()), "
            + "('100001', 910002, 'SY910002', 900001, 'wm-test-external-2', 100, 'mock', "
            + "'WD-TEST-910002', '1', '测试失败', 'F-TEST-910002', now())");
    }

    private void seedScopedUser() {
        seedScopedUser(false);
    }

    private void seedScopedUser(boolean canExport) {
        jdbcTemplate.update("insert into sys_role (role_id, tenant_id, role_name, role_key, role_sort, data_scope, "
            + "menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time) "
            + "values (900901, '100001', '溯源记录门店范围', 'itrecordscope', 9, '2', 1, 1, '0', '0', 1, now())");
        jdbcTemplate.update("insert into sys_user (user_id, tenant_id, dept_id, user_name, nick_name, user_type, "
            + "password, status, del_flag, create_time) values (900901, '100001', 900001, 'itrecord', "
            + "'溯源记录受限用户', 'sys_user', ?, '0', '0', now())", PASSWORD_HASH);
        jdbcTemplate.update("insert into sys_user_role (user_id, role_id) values (900901, 900901)");
        jdbcTemplate.update("insert into sys_role_menu (role_id, menu_id) values (900901, 9000), (900901, 9013)");
        if (canExport) {
            jdbcTemplate.update("insert into sys_role_menu (role_id, menu_id) values (900901, 901302)");
        }
        jdbcTemplate.update("insert into user_store_scope (tenant_id, user_id, store_id, create_by, create_time) "
            + "values ('100001', 900901, 900001, 1, now())");
    }

    private void seedRecordFixture(boolean includeTenantBCode) {
        jdbcTemplate.update("insert into merchant (id, tenant_id, code, name, password, status, create_time) "
            + "values (900003, '100001', 'M002', '测试商家A2', ?, '0', now())", PASSWORD_HASH);
        jdbcTemplate.update("insert into store (id, tenant_id, merchant_id, code, name, password, status, create_time) "
            + "values (900003, '100001', 900003, 'S002', '测试门店A2', ?, '0', now())", PASSWORD_HASH);

        jdbcTemplate.update("insert into qrcode_activity (id, tenant_id, name, status, reward_rule, per_user_limit, "
            + "budget_limit_fen, budget_used_fen, create_time) values (900001, '100001', '记录测试活动', '1', "
            + "'{\"type\":\"fixed\",\"amountFen\":100}', 1, 0, 0, now())");
        jdbcTemplate.update("insert into qrcode_batch (id, tenant_id, activity_id, batch_name, source_file, "
            + "generate_mode, total_rows, total_quantity, success_rows, fail_rows, create_time) "
            + "values (900001, '100001', 900001, '记录测试批次', null, 'sku', 2, 2, 2, 0, now())");

        insertOrder(910001, 900001, 900001, "SO-RECORD-A1", "REQ-RECORD-A1");
        insertOrder(910002, 900003, 900003, "SO-RECORD-A2", "REQ-RECORD-A2");
        insertCode(910001, TENANT_A, "SY910001", 900001, 900001, "SO-RECORD-A1");
        insertCode(910002, TENANT_A, "SY910002", 900001, 900002, "SO-RECORD-A2");
        jdbcTemplate.update("insert into sale_order_qrcode (tenant_id, order_id, item_id, code_id, unique_value, create_time) "
            + "values ('100001', 910001, 910001, 910001, 'SY910001', now()), "
            + "('100001', 910002, 910002, 910002, 'SY910002', now())");
        jdbcTemplate.update("insert into qrcode_scan_log (tenant_id, code_id, unique_value, scene, result, reason, "
            + "scanner_type, scanner_id, create_time) values ('100001', 910001, 'SY910001', 'store_report', "
            + "'normal', null, 'staff', '900001', now())");

        if (includeTenantBCode) {
            insertCode(910003, "100002", "SY910003", 900002, 900003, null);
        }
    }

    private void insertOrder(long id, long merchantId, long storeId, String orderNo, String requestId) {
        jdbcTemplate.update("insert into sale_order (id, tenant_id, store_id, merchant_id, order_no, request_id, "
            + "status, source, total_qty, total_amount, returned_qty, biz_date, create_time) values (?, '100001', ?, ?, "
            + "?, ?, 'submitted', 'scan', 1, 199.00, 0, curdate(), now())", id, storeId, merchantId, orderNo, requestId);
    }

    private void insertCode(long id, String tenantId, String traceCode, long productId, long skuId, String orderNo) {
        jdbcTemplate.update("insert into qrcode_unique_code (id, tenant_id, unique_value, barcode, product_id, sku_id, "
            + "seq_num, seq_len, activity_id, batch_id, status, report_order_no, report_time, create_time, update_time) "
            + "values (?, ?, ?, '690000000001', ?, ?, ?, 6, 900001, 900001, ?, ?, now(), now(), now())",
            id, tenantId, traceCode, productId, skuId, id, orderNo == null ? "0" : "1", orderNo);
    }

    private void insertItemCode(long id, String traceCode, String itemCode, long itemSeq) {
        jdbcTemplate.update("insert into qrcode_unique_code (id, tenant_id, unique_value, item_code, item_seq_num, "
            + "item_seq_len, barcode, product_id, sku_id, activity_id, batch_id, status, create_time, update_time) "
            + "values (?, '100001', ?, ?, ?, 4, '690000000001', 900001, 900001, 900001, 900001, '0', now(), now())",
            id, traceCode, itemCode, itemSeq);
    }

    private void seedPaymentOrders(boolean includeTenantB) {
        jdbcTemplate.update("insert into qrcode_wework_bind (id, tenant_id, code_id, unique_value, external_userid, "
            + "external_userid_hash, create_time) values (910001, '100001', 910001, 'SY910001', "
            + "'wm-test-external-0001', repeat('a', 64), now()), "
            + "(910002, '100001', 910002, 'SY910002', 'wm-test-external-0002', repeat('c', 64), now())");
        jdbcTemplate.update("update qrcode_unique_code set claim_inflight_no = ? where id = 910001",
            "1600000001202612060000000001");
        jdbcTemplate.update("insert into qrcode_payment_order (id, tenant_id, code_id, unique_value, activity_id, "
            + "bind_id, user_hash, mch_billno, amount_fen, channel, status, query_count, request_time, "
            + "last_query_time, next_query_time, create_time, update_time) values "
            + "(920001, '100001', 910001, 'SY910001', 900001, 910001, repeat('b', 64), ?, 100, 'mock', "
            + "'UNKNOWN', 0, now(), now(), now(), now(), now()), "
            + "(920002, '100001', 910002, 'SY910002', 900001, 910002, repeat('d', 64), "
            + "'1600000001202612060000000002', 100, 'mock', 'PROCESSING', 0, now(), now(), now(), now(), now())",
            "1600000001202612060000000001");
        if (includeTenantB) {
            jdbcTemplate.update("insert into qrcode_payment_order (id, tenant_id, code_id, unique_value, activity_id, "
                + "bind_id, user_hash, mch_billno, amount_fen, channel, status, query_count, create_time, update_time) "
                + "values (920003, '100002', 910003, 'SY910003', 900001, 910003, repeat('e', 64), "
                + "'1600000002202612060000000003', 100, 'mock', 'PROCESSING', 0, now(), now())");
        }
    }
}
