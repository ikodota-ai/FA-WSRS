package org.dromara.fawrs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.common.excel.utils.ExcelUtil;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.service.QrcodeImportRow;
import org.dromara.fawrs.qrcode.service.QrcodeSignService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 活码导入生成集成测试（M11-11.3）
 * 矩阵：活动 CRUD 与状态机 / Excel 导入（成败计数+明细）/ 序号续排 / 超位扩位 / QR zip 与码值导出 /
 * 租户隔离 / 菜单权限闸 / sign 服务属性
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-qrcode-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-qrcode-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class QrcodeImportIntegrationTest {

    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String TENANT_A = "100001";
    private static final String TENANT_B = "100002";
    private static final String BARCODE1 = "690000000001";
    private static final String BARCODE2 = "690000000002";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private QrcodeSignService signService;

    @BeforeEach
    void resetGlobalSequence() {
        jdbcTemplate.update("update qrcode_trace_sequence set current_value = 0 where id = 1");
    }

    // ---------- 基础工具 ----------

    private String login(String tenantId, String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                .header("clientid", ADMIN_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"tenantId\":\"" + tenantId + "\",\"username\":\"" + username + "\",\"password\":\"" + password
                    + "\",\"clientId\":\"" + ADMIN_CLIENT_ID + "\",\"grantType\":\"password\"}").getBytes(StandardCharsets.UTF_8)))
            .andReturn();
        JsonNode root = readJson(result);
        assertEquals(200, root.get("code").asInt(), "登录失败：" + root);
        return root.at("/data/access_token").asText();
    }

    private JsonNode call(String token, String method, String url, String body) throws Exception {
        var request = switch (method) {
            case "POST" -> post(url);
            case "PUT" -> put(url);
            case "DELETE" -> delete(url);
            default -> get(url);
        };
        request.header("clientid", ADMIN_CLIENT_ID);
        request.header("Authorization", "Bearer " + token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body.getBytes(StandardCharsets.UTF_8));
        }
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        return readJson(result);
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private long createActivity(String token, String name) throws Exception {
        JsonNode created = call(token, "POST", "/fawrs/qrcode/activity",
            "{\"name\":\"" + name + "\",\"claimStartTime\":\"2026-01-01 00:00:00\",\"claimEndTime\":\"2026-12-31 23:59:59\","
                + "\"rewardRule\":\"{\\\"type\\\":\\\"fixed\\\",\\\"amountFen\\\":100}\",\"perUserLimit\":1,\"budgetLimitFen\":100000}");
        assertEquals(200, created.get("code").asInt(), "创建活动失败：" + created);
        return created.at("/data").asLong();
    }

    private long createEnabledActivity(String token, String name) throws Exception {
        long id = createActivity(token, name);
        JsonNode enabled = call(token, "PUT", "/fawrs/qrcode/activity/" + id + "/status/1", null);
        assertEquals(200, enabled.get("code").asInt(), "启用失败：" + enabled);
        return id;
    }

    private byte[] buildExcel(List<QrcodeImportRow> rows) throws Exception {
        ByteArrayOutputStream os = new ByteArrayOutputStream();
        ExcelUtil.exportExcel(rows, "活码导入", QrcodeImportRow.class, os);
        return os.toByteArray();
    }

    private QrcodeImportRow row(String barcode, Integer quantity, Integer seqLen, String batchName) {
        QrcodeImportRow row = new QrcodeImportRow();
        row.setBarcode(barcode);
        row.setQuantity(quantity);
        row.setSeqLen(seqLen);
        row.setBatchName(batchName);
        return row;
    }

    private JsonNode importExcel(String token, long activityId, byte[] excel) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "codes.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", excel);
        MvcResult result = mockMvc.perform(multipart("/fawrs/qrcode/batch/import")
                .file(file)
                .param("activityId", String.valueOf(activityId))
                .header("clientid", ADMIN_CLIENT_ID)
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk()).andReturn();
        return readJson(result);
    }

    private List<String> zipEntryNames(String token, long batchId) throws Exception {
        MvcResult result = mockMvc.perform(get("/fawrs/qrcode/batch/" + batchId + "/qrcode.zip")
                .header("clientid", ADMIN_CLIENT_ID)
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk()).andReturn();
        List<String> names = new ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(result.getResponse().getContentAsByteArray()))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                names.add(entry.getName());
            }
        }
        return names;
    }

    private void assertZipDownload(MvcResult result, String message) {
        byte[] body = result.getResponse().getContentAsByteArray();
        boolean zipPayload = body.length > 4 && body[0] == 'P' && body[1] == 'K';
        String preview = new String(body, 0, Math.min(body.length, 300), StandardCharsets.UTF_8);
        assertTrue(zipPayload, message + "，实际响应：" + preview);
    }

    // ---------- 测试矩阵 ----------

    @Test
    @DisplayName("活动 CRUD 与状态机：规则/时间窗校验；草稿⇄启用⇄停用→结束；启用中不可删")
    void activityCrud() throws Exception {
        String csa = login(TENANT_A, "csa", "123456");

        JsonNode ruleConfig = call(csa, "GET", "/fawrs/qrcode/activity/rule-config", null);
        assertEquals(200, ruleConfig.get("code").asInt(), "读取活动规则配置失败：" + ruleConfig);
        assertEquals(100, ruleConfig.at("/data/minRedpackFen").asInt(), "最低红包金额应取后端配置");

        JsonNode badRule = call(csa, "POST", "/fawrs/qrcode/activity",
            "{\"name\":\"x\",\"rewardRule\":\"not-json\"}");
        assertNotEquals(200, badRule.get("code").asInt(), "非法规则 JSON 应拒绝：" + badRule);

        JsonNode badRule2 = call(csa, "POST", "/fawrs/qrcode/activity",
            "{\"name\":\"x\",\"rewardRule\":\"{\\\"type\\\":\\\"random\\\",\\\"minFen\\\":200,\\\"maxFen\\\":100}\"}");
        assertNotEquals(200, badRule2.get("code").asInt(), "区间倒置应拒绝：" + badRule2);

        long id = createActivity(csa, "夏季扫码红包");

        JsonNode deleteEnabled = call(csa, "PUT", "/fawrs/qrcode/activity/" + id + "/status/1", null);
        assertEquals(200, deleteEnabled.get("code").asInt());
        JsonNode del = call(csa, "DELETE", "/fawrs/qrcode/activity/" + id, null);
        assertNotEquals(200, del.get("code").asInt(), "启用中不可删：" + del);

        JsonNode page = call(csa, "GET", "/fawrs/qrcode/activity/page?pageNum=1&pageSize=10", null);
        assertEquals(1, page.at("/total").asInt(), "分页含新活动：" + page);
        assertEquals("夏季扫码红包", page.at("/rows/0/name").asText());

        JsonNode edited = call(csa, "PUT", "/fawrs/qrcode/activity/" + id,
            "{\"name\":\"改名活动\",\"claimStartTime\":\"2026-01-01 00:00:00\",\"claimEndTime\":\"2026-12-31 23:59:59\","
                + "\"rewardRule\":\"{\\\"type\\\":\\\"random\\\",\\\"minFen\\\":100,\\\"maxFen\\\":200}\",\"perUserLimit\":2}");
        assertEquals(200, edited.get("code").asInt(), "编辑失败：" + edited);
        JsonNode detail = call(csa, "GET", "/fawrs/qrcode/activity/" + id, null);
        assertEquals("改名活动", detail.at("/data/name").asText());
        assertEquals(0, detail.at("/data/perUserLimit").asInt(), "每用户限领已废弃，编辑时也必须归一为 0");

        assertEquals(200, call(csa, "PUT", "/fawrs/qrcode/activity/" + id + "/status/2", null).get("code").asInt(), "停用");
        assertEquals(200, call(csa, "PUT", "/fawrs/qrcode/activity/" + id + "/status/1", null).get("code").asInt(), "再启用");
        assertEquals(200, call(csa, "PUT", "/fawrs/qrcode/activity/" + id + "/status/3", null).get("code").asInt(), "结束");
        JsonNode reenable = call(csa, "PUT", "/fawrs/qrcode/activity/" + id + "/status/1", null);
        assertNotEquals(200, reenable.get("code").asInt(), "终态不可回流转：" + reenable);
    }

    @Test
    @DisplayName("启用校验：无领奖时间窗不可启用")
    void enableRequiresWindow() throws Exception {
        String csa = login(TENANT_A, "csa", "123456");
        JsonNode created = call(csa, "POST", "/fawrs/qrcode/activity",
            "{\"name\":\"无窗活动\",\"rewardRule\":\"{\\\"type\\\":\\\"fixed\\\",\\\"amountFen\\\":100}\"}");
        assertEquals(200, created.get("code").asInt());
        long id = created.at("/data").asLong();
        JsonNode enabled = call(csa, "PUT", "/fawrs/qrcode/activity/" + id + "/status/1", null);
        assertNotEquals(200, enabled.get("code").asInt(), "无时间窗启用应拒绝：" + enabled);
    }

    @Test
    @DisplayName("Excel 导入：成败计数与失败明细；按批次号分组；zip 条目=生成码")
    void importFlow() throws Exception {
        String csa = login(TENANT_A, "csa", "123456");
        long activityId = createEnabledActivity(csa, "导入测试");

        byte[] excel = buildExcel(List.of(
            row(BARCODE1, 3, 4, "B001"),
            row(BARCODE2, 2, 4, "B001"),
            row(null, 1, 4, "B001"),
            row("690000000003", 0, 4, "B001")));
        JsonNode imported = importExcel(csa, activityId, excel);
        assertEquals(200, imported.get("code").asInt(), "导入失败：" + imported);
        JsonNode batch = imported.at("/data/0");
        assertEquals("B001", batch.at("/batchName").asText());
        assertEquals(4, batch.at("/totalRows").asInt(), "4 数据行");
        assertEquals(2, batch.at("/successRows").asInt(), "2 行合法");
        assertEquals(2, batch.at("/failRows").asInt(), "2 行非法");
        assertTrue(batch.at("/failDetail").asText().contains("条码不能为空"), "失败明细含原因：" + batch);
        long batchId = batch.at("/id").asLong();

        List<String> names = zipEntryNames(csa, batchId);
        assertEquals(5, names.size(), "QR zip 5 个码：" + names);
        assertTrue(names.contains("SY0001.png") && names.contains("SY0003.png"), names.toString());
        assertTrue(names.contains("SY0004.png") && names.contains("SY0005.png"), names.toString());

        MvcResult export = mockMvc.perform(get("/fawrs/qrcode/batch/" + batchId + "/export")
                .header("clientid", ADMIN_CLIENT_ID)
                .header("Authorization", "Bearer " + csa))
            .andExpect(status().isOk()).andReturn();
        assertTrue(export.getResponse().getContentAsByteArray().length > 500, "导出 Excel 非空");

        MvcResult postZip = mockMvc.perform(post("/fawrs/qrcode/batch/" + batchId + "/qrcode.zip")
                .header("clientid", ADMIN_CLIENT_ID)
                .header("Authorization", "Bearer " + csa))
            .andExpect(status().isOk()).andReturn();
        assertZipDownload(postZip, "旧前端 POST 下载 QR zip 应兼容");

        MvcResult postExport = mockMvc.perform(post("/fawrs/qrcode/batch/" + batchId + "/export")
                .header("clientid", ADMIN_CLIENT_ID)
                .header("Authorization", "Bearer " + csa))
            .andExpect(status().isOk()).andReturn();
        assertZipDownload(postExport, "旧前端 POST 下载码值 Excel 应兼容");

        JsonNode batchPage = call(csa, "GET", "/fawrs/qrcode/batch/page?activityId=" + activityId + "&pageNum=1&pageSize=10", null);
        assertEquals(1, batchPage.at("/total").asInt(), "批次分页 1 行");
    }

    @Test
    @DisplayName("全局溯源序号续排与超位扩位：二次导入续排；9999 后扩位 10000")
    void seqContinueAndExpand() throws Exception {
        String csa = login(TENANT_A, "csa", "123456");
        long activityId = createEnabledActivity(csa, "续排测试");

        JsonNode first = importExcel(csa, activityId, buildExcel(List.of(row(BARCODE1, 2, 4, "B1"))));
        long b1 = first.at("/data/0/id").asLong();
        assertTrue(zipEntryNames(csa, b1).contains("SY0002.png"));

        JsonNode second = importExcel(csa, activityId, buildExcel(List.of(row(BARCODE1, 2, 4, "B2"))));
        long b2 = second.at("/data/0/id").asLong();
        List<String> b2Names = zipEntryNames(csa, b2);
        assertTrue(b2Names.contains("SY0003.png") && b2Names.contains("SY0004.png"),
            "二次导入全局序号续排：" + b2Names);

        jdbcTemplate.update("update qrcode_trace_sequence set current_value = 9998 where id = 1");

        JsonNode third = importExcel(csa, activityId, buildExcel(List.of(row(BARCODE1, 2, 4, "B3"))));
        long b3 = third.at("/data/0/id").asLong();
        List<String> b3Names = zipEntryNames(csa, b3);
        assertTrue(b3Names.contains("SY9999.png"), "生成 SY9999：" + b3Names);
        assertTrue(b3Names.contains("SY10000.png"), "9999 后扩位 10000：" + b3Names);
    }

    @Test
    @DisplayName("租户隔离与权限闸：B 不可见 A 活动/越权导入被拒；无菜单用户 403")
    void tenantIsolationAndPermGate() throws Exception {
        String csa = login(TENANT_A, "csa", "123456");
        long activityId = createEnabledActivity(csa, "隔离测试");

        String csb = login(TENANT_B, "csb", "123456");
        JsonNode bPage = call(csb, "GET", "/fawrs/qrcode/activity/page?pageNum=1&pageSize=10", null);
        assertEquals(0, bPage.at("/total").asInt(), "B 不可见 A 活动");
        JsonNode bDetail = call(csb, "GET", "/fawrs/qrcode/activity/" + activityId, null);
        assertNotEquals(200, bDetail.get("code").asInt(), "B 越权详情应拒绝：" + bDetail);
        JsonNode bImport = importExcel(csb, activityId, buildExcel(List.of(row(BARCODE1, 1, 4, "BX"))));
        assertNotEquals(200, bImport.get("code").asInt(), "B 越权导入应拒绝：" + bImport);

        String itqr = login(TENANT_A, "itqr", "123456");
        assertEquals(403, call(itqr, "GET", "/fawrs/qrcode/activity/page", null).get("code").asInt(), "无活码菜单应 403");
        assertEquals(403, call(itqr, "POST", "/fawrs/qrcode/activity",
            "{\"name\":\"x\",\"rewardRule\":\"{\\\"type\\\":\\\"fixed\\\",\\\"amountFen\\\":100}\"}").get("code").asInt());
    }

    @Test
    @DisplayName("sign 服务属性：16 位定长、确定性、活动敏感、QR 内容含 c/s 参数")
    void signProperties() {
        TenantHelper.dynamic(TENANT_A, () -> {
            String sign = signService.sign(TENANT_A, "V0001", 100L);
            assertEquals(16, sign.length());
            assertEquals(sign, signService.sign(TENANT_A, "V0001", 100L), "确定性");
            assertTrue(signService.verify(TENANT_A, "V0001", 100L, sign));
            assertFalse(signService.verify(TENANT_A, "V0001", 101L, sign), "活动敏感");
            String content = signService.qrContent(TENANT_A, "V0001", 100L);
            assertTrue(content.contains("?c=V0001&s=" + sign), "QR 内容：" + content);
        });
    }
}
