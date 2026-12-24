package org.dromara.fawrs;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeScanLog;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeScanLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.service.QrcodeSignService;
import org.dromara.fawrs.sales.domain.SaleOrderQrcode;
import org.dromara.fawrs.sales.mapper.SaleOrderQrcodeMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 活码扫码上报集成测试（M11-11.4，PRD §18.3/§18.6）
 * 矩阵：扫码分流（普通条码/活码URL/非法sign）→ scan_log 留痕 → 提交整单翻「已上报」→ 部分退/作废回滚「未上报」→
 * 已上报重复扫/已领奖再扫再报异常文案 → 提交校验（数量不一致/重复码/跨租户/条码不匹配）→ 幂等重放
 * <p>种子：企业A(100001) 门店S001/店员王小花；商品 690000000001/690000000002=199元；企业B(100002) 门店S901</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-qrreport-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-qrreport-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class QrcodeReportIntegrationTest {

    private static final String CLIENT_ID = "fawrsapp";
    private static final String TENANT_A = "100001";
    private static final String TENANT_B = "100002";
    private static final String BARCODE1 = "690000000001";
    private static final String BARCODE2 = "690000000002";
    private static final long ACTIVITY_ID = 900001L;
    private static final long BATCH_ID = 900001L;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private QrcodeUniqueCodeMapper uniqueCodeMapper;
    @Autowired
    private QrcodeScanLogMapper scanLogMapper;
    @Autowired
    private SaleOrderQrcodeMapper orderQrcodeMapper;
    @Autowired
    private QrcodeSignService signService;
    @Autowired
    private QrcodeActivityMapper activityMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    // ---------- 基础工具 ----------

    private String loginStore(String code) throws Exception {
        MvcResult result = mockMvc.perform(post("/store-api/auth/login")
                .header("clientid", CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"identity\":\"store\",\"code\":\"" + code + "\",\"password\":\"123456\"}")
                    .getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = readJson(result);
        assertEquals(200, root.get("code").asInt(), "登录失败：" + root);
        return root.at("/data/access_token").asText();
    }

    private JsonNode postJson(String token, String url, String body) throws Exception {
        MvcResult result = mockMvc.perform(post(url)
                .headers(auth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        return readJson(result);
    }

    private HttpHeaders auth(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("clientid", CLIENT_ID);
        headers.add("Authorization", "Bearer " + token);
        return headers;
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /** 造码（指定企业/条码/唯一值/状态） */
    private void seedCode(String tenantId, String uniqueValue, String barcode, String status) {
        seedSkuCode(tenantId, uniqueValue, barcode, null, null, status);
    }

    private void seedSkuCode(String tenantId, String uniqueValue, String barcode, Long productId, Long skuId,
                             String status) {
        TenantHelper.dynamic(tenantId, () -> {
            QrcodeUniqueCode code = new QrcodeUniqueCode();
            code.setTenantId(tenantId);
            code.setUniqueValue(uniqueValue);
            code.setBarcode(barcode);
            code.setProductId(productId);
            code.setSkuId(skuId);
            code.setSeqNum(1L);
            code.setSeqLen(4);
            code.setActivityId(ACTIVITY_ID);
            code.setBatchId(BATCH_ID);
            code.setStatus(status);
            code.setCreateTime(LocalDateTime.now());
            uniqueCodeMapper.insert(code);
        });
    }

    /** 活码 URL（真实 sign） */
    private String qrOf(String tenantId, String uniqueValue) {
        return TenantHelper.dynamic(tenantId,
            () -> "http://test.local/r?c=" + uniqueValue + "&s=" + signService.sign(tenantId, uniqueValue, ACTIVITY_ID));
    }

    private QrcodeUniqueCode codeOf(String tenantId, String uniqueValue) {
        return TenantHelper.dynamic(tenantId, () -> uniqueCodeMapper.selectOne(new LambdaQueryWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getUniqueValue, uniqueValue)));
    }

    private List<QrcodeScanLog> scanLogs(String tenantId) {
        return TenantHelper.dynamic(tenantId, () -> scanLogMapper.selectList(new LambdaQueryWrapper<QrcodeScanLog>()
            .orderByAsc(QrcodeScanLog::getId)));
    }

    private List<SaleOrderQrcode> links(String tenantId, long orderId) {
        return TenantHelper.dynamic(tenantId, () -> orderQrcodeMapper.selectList(new LambdaQueryWrapper<SaleOrderQrcode>()
            .eq(SaleOrderQrcode::getOrderId, orderId).orderByAsc(SaleOrderQrcode::getId)));
    }

    private JsonNode scan(String token, String content) throws Exception {
        String body = "{\"content\":\"" + content.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}";
        return postJson(token, "/store-api/sale/scan", body);
    }

    // ---------- 用例 ----------

    @Test
    @DisplayName("主链路：扫活码→重复扫只记录→提交整单翻已上报→部分退/作废回滚未上报")
    void scanReportFlipAndRollback() throws Exception {
        seedCode(TENANT_A, BARCODE1 + "0001", BARCODE1, QrcodeUniqueCode.STATUS_UNREPORTED);
        seedCode(TENANT_A, BARCODE1 + "0002", BARCODE1, QrcodeUniqueCode.STATUS_UNREPORTED);
        String token = loginStore("S001");

        // 普通条码分流（无 qrcode 节点）
        JsonNode plain = scan(token, BARCODE2);
        assertEquals(200, plain.get("code").asInt(), "普通条码：" + plain);
        assertTrue(plain.at("/data/qrcode").isMissingNode(), "普通条码不带 qrcode 节点");

        // 活码扫码：命中商品快照 + 唯一值；上报前重复扫码允许
        JsonNode hit = scan(token, qrOf(TENANT_A, BARCODE1 + "0001"));
        assertEquals(200, hit.get("code").asInt(), "活码扫码：" + hit);
        assertEquals(BARCODE1, hit.at("/data/barcode").asText());
        assertEquals("测试运动鞋", hit.at("/data/productName").asText());
        assertEquals(BARCODE1 + "0001", hit.at("/data/qrcode/uniqueValue").asText());
        assertEquals(200, scan(token, qrOf(TENANT_A, BARCODE1 + "0001")).get("code").asInt(), "上报前重复扫码允许");
        assertEquals(2, scanLogs(TENANT_A).stream()
            .filter(l -> QrcodeScanLog.RESULT_NORMAL.equals(l.getResult())).count(), "两次正常留痕");
        assertEquals(QrcodeUniqueCode.STATUS_UNREPORTED, codeOf(TENANT_A, BARCODE1 + "0001").getStatus(), "扫码不翻状态");

        // 提交整单翻「已上报」
        JsonNode submit = postJson(token, "/store-api/sale/submit",
            "{\"requestId\":\"qr-req-001\",\"items\":[{\"barcode\":\"" + BARCODE1 + "\",\"qty\":2,"
                + "\"uniqueValues\":[\"" + BARCODE1 + "0001\",\"" + BARCODE1 + "0002\"]}]}");
        assertEquals(200, submit.get("code").asInt(), "提交失败：" + submit);
        long orderId = submit.at("/data/orderId").asLong();
        String orderNo = submit.at("/data/orderNo").asText();
        QrcodeUniqueCode c1 = codeOf(TENANT_A, BARCODE1 + "0001");
        assertEquals(QrcodeUniqueCode.STATUS_REPORTED, c1.getStatus());
        assertEquals(orderNo, c1.getReportOrderNo());
        assertTrue(c1.getReportTime() != null, "上报时间落库");
        assertEquals(900001L, c1.getReportMerchantId());
        assertEquals(900001L, c1.getReportStoreId());
        assertEquals("store", c1.getReportOperatorType());
        assertEquals("测试门店A1", c1.getReportOperatorName());
        assertEquals(QrcodeUniqueCode.STATUS_REPORTED, codeOf(TENANT_A, BARCODE1 + "0002").getStatus());
        assertEquals(2, links(TENANT_A, orderId).size(), "关联行 2 条");

        // 部分退 1 件 → 回滚 1 个码，另 1 个保持已上报
        JsonNode partial = postJson(token, "/store-api/sale/return",
            "{\"requestId\":\"qr-rt-001\",\"orderId\":" + orderId + ",\"type\":\"partial\",\"reason\":\"退一件\","
                + "\"items\":[{\"orderItemId\":" + firstItemId(token, orderId) + ",\"qty\":1}]}");
        assertEquals(200, partial.get("code").asInt(), "部分退失败：" + partial);
        String partialReturnNo = partial.at("/data/returnNo").asText();
        long unreported = List.of(codeOf(TENANT_A, BARCODE1 + "0001"), codeOf(TENANT_A, BARCODE1 + "0002")).stream()
            .filter(c -> QrcodeUniqueCode.STATUS_UNREPORTED.equals(c.getStatus())).count();
        assertEquals(1, unreported, "部分退回滚 1 个码");
        QrcodeUniqueCode returned = List.of(codeOf(TENANT_A, BARCODE1 + "0001"),
                codeOf(TENANT_A, BARCODE1 + "0002")).stream()
            .filter(c -> QrcodeUniqueCode.STATUS_UNREPORTED.equals(c.getStatus())).findFirst().orElseThrow();
        assertEquals("1", returned.getReturnFlag());
        assertEquals(partialReturnNo, returned.getReturnOrderNo());
        assertTrue(returned.getReturnTime() != null);

        // 整单作废 → 剩余码全部回滚
        JsonNode voided = postJson(token, "/store-api/sale/return",
            "{\"requestId\":\"qr-rt-002\",\"orderId\":" + orderId + ",\"type\":\"void\",\"reason\":\"整单作废\"}");
        assertEquals(200, voided.get("code").asInt(), "作废失败：" + voided);
        String voidReturnNo = voided.at("/data/returnNo").asText();
        QrcodeUniqueCode r1 = codeOf(TENANT_A, BARCODE1 + "0001");
        QrcodeUniqueCode r2 = codeOf(TENANT_A, BARCODE1 + "0002");
        assertEquals(QrcodeUniqueCode.STATUS_UNREPORTED, r1.getStatus());
        assertEquals(QrcodeUniqueCode.STATUS_UNREPORTED, r2.getStatus());
        assertNull(r1.getReportOrderNo(), "回滚清单号");
        assertNull(r2.getReportTime(), "回滚清时间");
        assertEquals("1", r1.getReturnFlag());
        assertEquals("1", r2.getReturnFlag());
        assertEquals(partialReturnNo, r1.getReturnOrderNo(), "首次退货码保留实际退货单号");
        assertEquals(voidReturnNo, r2.getReturnOrderNo());
        assertEquals(2, links(TENANT_A, orderId).size(), "关联行保留作历史");

        JsonNode resubmit = postJson(token, "/store-api/sale/submit",
            "{\"requestId\":\"qr-req-003\",\"items\":[{\"barcode\":\"" + BARCODE1 + "\",\"qty\":1,"
                + "\"uniqueValues\":[\"" + BARCODE1 + "0001\"]}]}");
        assertEquals(200, resubmit.get("code").asInt(), "退货后重新上报：" + resubmit);
        QrcodeUniqueCode reused = codeOf(TENANT_A, BARCODE1 + "0001");
        assertEquals(QrcodeUniqueCode.STATUS_REPORTED, reused.getStatus());
        assertEquals("0", reused.getReturnFlag());
        assertNull(reused.getReturnTime());
        assertNull(reused.getReturnOrderNo());
        assertEquals(resubmit.at("/data/orderNo").asText(), reused.getReportOrderNo());
    }

    @Test
    @DisplayName("已领奖码退货：保持已领奖与金额，只追加退货标记")
    void claimedCodeReturnKeepsClaimAndMarksReturned() throws Exception {
        seedCode(TENANT_A, BARCODE1 + "0001", BARCODE1, QrcodeUniqueCode.STATUS_UNREPORTED);
        String token = loginStore("S001");
        JsonNode submit = postJson(token, "/store-api/sale/submit",
            "{\"requestId\":\"qr-req-claimed-return\",\"items\":[{\"barcode\":\"" + BARCODE1
                + "\",\"qty\":1,\"uniqueValues\":[\"" + BARCODE1 + "0001\"]}]}");
        assertEquals(200, submit.get("code").asInt(), "提交失败：" + submit);
        long orderId = submit.at("/data/orderId").asLong();

        TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeUniqueCode code = codeOf(TENANT_A, BARCODE1 + "0001");
            code.setStatus(QrcodeUniqueCode.STATUS_CLAIMED);
            code.setClaimBindId(900001L);
            code.setClaimAmount(188);
            code.setClaimTime(LocalDateTime.now());
            uniqueCodeMapper.updateById(code);
        });

        JsonNode voided = postJson(token, "/store-api/sale/return",
            "{\"requestId\":\"qr-rt-claimed-return\",\"orderId\":" + orderId
                + ",\"type\":\"void\",\"reason\":\"顾客退货\"}");
        assertEquals(200, voided.get("code").asInt(), "已领奖退货失败：" + voided);

        QrcodeUniqueCode claimed = codeOf(TENANT_A, BARCODE1 + "0001");
        assertEquals(QrcodeUniqueCode.STATUS_CLAIMED, claimed.getStatus());
        assertEquals(188, claimed.getClaimAmount());
        assertNotNull(claimed.getClaimTime());
        assertEquals(900001L, claimed.getClaimBindId());
        assertEquals("1", claimed.getReturnFlag());
        assertEquals(voided.at("/data/returnNo").asText(), claimed.getReturnOrderNo());
    }

    private long firstItemId(String token, long orderId) throws Exception {
        MvcResult result = mockMvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/store-api/sale/" + orderId)
                    .headers(auth(token)))
            .andExpect(status().isOk()).andReturn();
        return readJson(result).at("/data/items/0/id").asLong();
    }

    @Test
    @DisplayName("防伪：sign 篡改/码不存在统一「无法验证的二维码，谨防假冒」+ 异常留痕")
    void invalidSignAndUnknownCode() throws Exception {
        seedCode(TENANT_A, BARCODE1 + "0001", BARCODE1, QrcodeUniqueCode.STATUS_UNREPORTED);
        String token = loginStore("S001");

        JsonNode forged = scan(token, "http://test.local/r?c=" + BARCODE1 + "0001&s=0000000000000000");
        assertNotEquals(200, forged.get("code").asInt(), "篡改 sign 应拒绝");
        assertTrue(forged.get("msg").asText().contains("谨防假冒"), forged.toString());

        JsonNode unknown = scan(token, "http://test.local/r?c=" + BARCODE1 + "9999&s=0000000000000000");
        assertNotEquals(200, unknown.get("code").asInt(), "不存在码应拒绝");
        assertTrue(unknown.get("msg").asText().contains("谨防假冒"), unknown.toString());

        // B 企业的码在 A 门店扫：验签不过（密钥不同）同样文案
        seedCode(TENANT_B, BARCODE2 + "9001", BARCODE2, QrcodeUniqueCode.STATUS_UNREPORTED);
        JsonNode foreign = scan(token, qrOf(TENANT_B, BARCODE2 + "9001"));
        assertNotEquals(200, foreign.get("code").asInt(), "跨租户码应拒绝");
        assertTrue(foreign.get("msg").asText().contains("谨防假冒"), foreign.toString());

        List<QrcodeScanLog> logs = scanLogs(TENANT_A);
        assertEquals(3, logs.stream().filter(l -> QrcodeScanLog.RESULT_ABNORMAL.equals(l.getResult())).count(),
            "三次异常留痕：" + logs.size());
        assertEquals(QrcodeScanLog.SCENE_STORE_REPORT, logs.get(0).getScene());
        assertEquals("store", logs.get(0).getScannerType());
    }

    @Test
    @DisplayName("状态拦截：已上报重复扫警告；已领奖再扫/再报「谨防假冒/重复使用」")
    void reportedAndClaimedRescan() throws Exception {
        seedCode(TENANT_A, BARCODE1 + "0001", BARCODE1, QrcodeUniqueCode.STATUS_UNREPORTED);
        seedCode(TENANT_A, BARCODE1 + "0002", BARCODE1, QrcodeUniqueCode.STATUS_CLAIMED);
        String token = loginStore("S001");

        JsonNode submit = postJson(token, "/store-api/sale/submit",
            "{\"requestId\":\"qr-req-101\",\"items\":[{\"barcode\":\"" + BARCODE1 + "\",\"qty\":1,"
                + "\"uniqueValues\":[\"" + BARCODE1 + "0001\"]}]}");
        assertEquals(200, submit.get("code").asInt(), "提交失败：" + submit);

        JsonNode rescan = scan(token, qrOf(TENANT_A, BARCODE1 + "0001"));
        assertNotEquals(200, rescan.get("code").asInt(), "已上报重复扫应警告");
        assertTrue(rescan.get("msg").asText().contains("已上报过销售"), rescan.toString());

        JsonNode claimedScan = scan(token, qrOf(TENANT_A, BARCODE1 + "0002"));
        assertNotEquals(200, claimedScan.get("code").asInt(), "已领奖再扫应拦截");
        assertTrue(claimedScan.get("msg").asText().contains("谨防假冒/重复使用"), claimedScan.toString());

        JsonNode claimedSubmit = postJson(token, "/store-api/sale/submit",
            "{\"requestId\":\"qr-req-102\",\"items\":[{\"barcode\":\"" + BARCODE1 + "\",\"qty\":1,"
                + "\"uniqueValues\":[\"" + BARCODE1 + "0002\"]}]}");
        assertNotEquals(200, claimedSubmit.get("code").asInt(), "已领奖再报应拦截");
        assertTrue(claimedSubmit.get("msg").asText().contains("谨防假冒/重复使用"), claimedSubmit.toString());

        List<QrcodeScanLog> logs = scanLogs(TENANT_A);
        assertEquals(2, logs.stream().filter(l -> QrcodeScanLog.RESULT_ABNORMAL.equals(l.getResult())).count(),
            "重复报+已领奖两条异常留痕");
    }

    @Test
    @DisplayName("提交校验：码数≠数量/同单重复码/跨租户码/条码不匹配，整单回滚码不动")
    void submitValidation() throws Exception {
        seedCode(TENANT_A, BARCODE1 + "0001", BARCODE1, QrcodeUniqueCode.STATUS_UNREPORTED);
        seedCode(TENANT_A, BARCODE2 + "0001", BARCODE2, QrcodeUniqueCode.STATUS_UNREPORTED);
        String token = loginStore("S001");

        JsonNode mismatch = postJson(token, "/store-api/sale/submit",
            "{\"requestId\":\"qr-req-201\",\"items\":[{\"barcode\":\"" + BARCODE1 + "\",\"qty\":2,"
                + "\"uniqueValues\":[\"" + BARCODE1 + "0001\"]}]}");
        assertNotEquals(200, mismatch.get("code").asInt());
        assertTrue(mismatch.get("msg").asText().contains("不一致"), mismatch.toString());

        JsonNode dup = postJson(token, "/store-api/sale/submit",
            "{\"requestId\":\"qr-req-202\",\"items\":[{\"barcode\":\"" + BARCODE1 + "\",\"qty\":2,"
                + "\"uniqueValues\":[\"" + BARCODE1 + "0001\",\"" + BARCODE1 + "0001\"]}]}");
        assertNotEquals(200, dup.get("code").asInt());
        assertTrue(dup.get("msg").asText().contains("重复"), dup.toString());

        seedCode(TENANT_B, BARCODE2 + "9001", BARCODE2, QrcodeUniqueCode.STATUS_UNREPORTED);
        JsonNode foreign = postJson(token, "/store-api/sale/submit",
            "{\"requestId\":\"qr-req-203\",\"items\":[{\"barcode\":\"" + BARCODE2 + "\",\"qty\":1,"
                + "\"uniqueValues\":[\"" + BARCODE2 + "9001\"]}]}");
        assertNotEquals(200, foreign.get("code").asInt());
        assertTrue(foreign.get("msg").asText().contains("活码不存在"), foreign.toString());

        JsonNode wrongBarcode = postJson(token, "/store-api/sale/submit",
            "{\"requestId\":\"qr-req-204\",\"items\":[{\"barcode\":\"" + BARCODE1 + "\",\"qty\":1,"
                + "\"uniqueValues\":[\"" + BARCODE2 + "0001\"]}]}");
        assertNotEquals(200, wrongBarcode.get("code").asInt());
        assertTrue(wrongBarcode.get("msg").asText().contains("不匹配"), wrongBarcode.toString());

        assertEquals(QrcodeUniqueCode.STATUS_UNREPORTED, codeOf(TENANT_A, BARCODE1 + "0001").getStatus(),
            "校验失败整单回滚，码保持未上报");
        assertEquals(QrcodeUniqueCode.STATUS_UNREPORTED, codeOf(TENANT_A, BARCODE2 + "0001").getStatus());
    }

    @Test
    @DisplayName("新溯源码：SY 码定位 SKU，提交使用 skuId+traceCodes，不依赖条码拼接")
    void traceCodeResolvesSkuAndReportsByTraceCode() throws Exception {
        seedSkuCode(TENANT_A, "SY0001", BARCODE1, 900001L, 900001L, QrcodeUniqueCode.STATUS_UNREPORTED);
        String token = loginStore("S001");

        JsonNode scan = scan(token, qrOf(TENANT_A, "SY0001"));
        assertEquals(200, scan.get("code").asInt(), "溯源码扫码：" + scan);
        assertEquals(900001L, scan.at("/data/sku/id").asLong());
        assertEquals(900001L, scan.at("/data/skuId").asLong());
        assertEquals("SY0001", scan.at("/data/qrcode/traceCode").asText());
        assertEquals("SY0001", scan.at("/data/qrcode/uniqueValue").asText());

        JsonNode submit = postJson(token, "/store-api/sale/submit",
            "{\"requestId\":\"qr-trace-001\",\"items\":[{\"skuId\":900001,\"barcode\":\"" + BARCODE1
                + "\",\"qty\":1,\"traceCodes\":[\"SY0001\"],\"uniqueValues\":[\"SY0001\"]}]}");
        assertEquals(200, submit.get("code").asInt(), "溯源码提交：" + submit);
        assertEquals(QrcodeUniqueCode.STATUS_REPORTED, codeOf(TENANT_A, "SY0001").getStatus());
    }

    @Test
    @DisplayName("新溯源码：提交 SKU 与码绑定 SKU 不一致时整单拒绝且不生成销售单")
    void rejectTraceCodeFromAnotherSku() throws Exception {
        seedSkuCode(TENANT_A, "SY0002", BARCODE1, 900001L, 900001L, QrcodeUniqueCode.STATUS_UNREPORTED);
        String token = loginStore("S001");

        JsonNode submit = postJson(token, "/store-api/sale/submit",
            "{\"requestId\":\"qr-trace-002\",\"items\":[{\"skuId\":900002,\"barcode\":\"" + BARCODE1
                + "\",\"qty\":1,\"traceCodes\":[\"SY0002\"]}]}");
        assertNotEquals(200, submit.get("code").asInt(), "跨 SKU 上报应拒绝：" + submit);
        assertTrue(submit.get("msg").asText().contains("不匹配"), submit.toString());
        assertEquals(QrcodeUniqueCode.STATUS_UNREPORTED, codeOf(TENANT_A, "SY0002").getStatus());
        assertEquals(0, jdbcTemplate.queryForObject(
            "select count(*) from sale_order where request_id = 'qr-trace-002'", Integer.class));
    }

    @Test
    @DisplayName("活动限制商家范围时，范围外门店不能上报")
    void rejectMerchantOutsideActivityScope() throws Exception {
        TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeActivity activity = new QrcodeActivity();
            activity.setId(ACTIVITY_ID);
            activity.setTenantId(TENANT_A);
            activity.setName("限定商家活动");
            activity.setStatus(QrcodeActivity.STATUS_ENABLED);
            activity.setRewardRule("{\"type\":\"fixed\",\"amountFen\":100}");
            activity.setPerUserLimit(1);
            activity.setBudgetLimitFen(0L);
            activity.setBudgetUsedFen(0L);
            activity.setMerchantScope("999999");
            activity.setCreateTime(LocalDateTime.now());
            activityMapper.insert(activity);
        });
        seedSkuCode(TENANT_A, "SY0003", BARCODE1, 900001L, 900001L, QrcodeUniqueCode.STATUS_UNREPORTED);
        String token = loginStore("S001");

        JsonNode submit = postJson(token, "/store-api/sale/submit",
            "{\"requestId\":\"qr-trace-003\",\"items\":[{\"skuId\":900001,\"qty\":1,"
                + "\"traceCodes\":[\"SY0003\"]}]}");
        assertNotEquals(200, submit.get("code").asInt(), "范围外商家应拒绝：" + submit);
        assertTrue(submit.get("msg").asText().contains("不在该活动"), submit.toString());
        assertEquals(QrcodeUniqueCode.STATUS_UNREPORTED, codeOf(TENANT_A, "SY0003").getStatus());
    }

    @Test
    @DisplayName("幂等：同 requestId 重放返回原单，码只翻一次、关联不重复")
    void idempotentResubmit() throws Exception {
        seedCode(TENANT_A, BARCODE1 + "0001", BARCODE1, QrcodeUniqueCode.STATUS_UNREPORTED);
        String token = loginStore("S001");
        String body = "{\"requestId\":\"qr-req-301\",\"items\":[{\"barcode\":\"" + BARCODE1 + "\",\"qty\":1,"
            + "\"uniqueValues\":[\"" + BARCODE1 + "0001\"]}]}";

        JsonNode first = postJson(token, "/store-api/sale/submit", body);
        assertEquals(200, first.get("code").asInt(), "首次提交：" + first);
        JsonNode second = postJson(token, "/store-api/sale/submit", body);
        assertEquals(200, second.get("code").asInt(), "重放提交：" + second);
        assertFalse(first.at("/data/duplicated").asBoolean());
        assertTrue(second.at("/data/duplicated").asBoolean());
        assertEquals(first.at("/data/orderId").asLong(), second.at("/data/orderId").asLong());

        assertEquals(QrcodeUniqueCode.STATUS_REPORTED, codeOf(TENANT_A, BARCODE1 + "0001").getStatus());
        assertEquals(1, links(TENANT_A, first.at("/data/orderId").asLong()).size(), "关联行仅 1 条");
    }
}
