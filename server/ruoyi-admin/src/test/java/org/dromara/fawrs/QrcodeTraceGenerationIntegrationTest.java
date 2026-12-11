package org.dromara.fawrs;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.common.excel.utils.ExcelUtil;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeBatch;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.dto.QrcodeGenerateBody;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.service.QrcodeGenerateService;
import org.dromara.fawrs.qrcode.service.QrcodeImportRow;
import org.dromara.fawrs.qrcode.service.QrcodeSecretService;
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

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-qrreport-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-qrreport-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class QrcodeTraceGenerationIntegrationTest {

    private static final String CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String TENANT_A = "100001";
    private static final String TENANT_B = "100002";
    private static final long SKU_A = 900001L;
    private static final long PRODUCT_A = 900001L;
    private static final long SKU_B = 900003L;
    private static final String BARCODE_A = "690000000001";

    @Autowired
    private QrcodeGenerateService generateService;
    @Autowired
    private QrcodeActivityMapper activityMapper;
    @Autowired
    private QrcodeUniqueCodeMapper uniqueCodeMapper;
    @Autowired
    private QrcodeSecretService secretService;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void generatesGloballyUniqueTraceCodesAcrossTenants() {
        resetSequence(0);
        long activityA = createActivity(TENANT_A, "跨租户A");
        long activityB = createActivity(TENANT_B, "跨租户B");

        QrcodeBatch batchA = generateAs(TENANT_A, activityA, SKU_A, 5, 4, "A批次");
        QrcodeBatch batchB = generateAs(TENANT_B, activityB, SKU_B, 3, 4, "B批次");

        List<QrcodeUniqueCode> codes = codesOfBatches(List.of(batchA.getId(), batchB.getId()));
        List<QrcodeUniqueCode> codesA = codes.stream().filter(code -> TENANT_A.equals(code.getTenantId())).toList();
        List<QrcodeUniqueCode> codesB = codes.stream().filter(code -> TENANT_B.equals(code.getTenantId())).toList();
        assertEquals(5, codesA.size());
        assertEquals(3, codesB.size());
        assertEquals(8, codes.stream().map(QrcodeUniqueCode::getUniqueValue).distinct().count());
        assertEquals(8, codes.stream().map(QrcodeUniqueCode::getSeqNum).distinct().count(),
            "全局序号不能按租户或 SKU 各自续排");
    }

    @Test
    void newGenerationDoesNotContainBarcodeAndKeepsSkuSnapshot() {
        resetSequence(0);
        long activityId = createActivity(TENANT_A, "SKU关联");
        QrcodeBatch batch = generateAs(TENANT_A, activityId, SKU_A, 2, 4, "SKU批次");

        List<QrcodeUniqueCode> codes = codesOfBatches(List.of(batch.getId()));
        assertEquals(2, codes.size());
        for (QrcodeUniqueCode code : codes) {
            assertTrue(code.getUniqueValue().startsWith("SY"), code.getUniqueValue());
            assertFalse(code.getUniqueValue().startsWith(BARCODE_A), "溯源码不得拼接厂家条码");
            assertEquals(PRODUCT_A, code.getProductId());
            assertEquals(SKU_A, code.getSkuId());
            assertNotNull(code.getBatchItemId());
            assertEquals(BARCODE_A, code.getBarcode());
        }

        Map<String, Object> item = jdbcTemplate.queryForMap("select product_id, sku_id, barcode_snapshot, product_snapshot "
            + "from qrcode_batch_item where batch_id = ?", batch.getId());
        assertEquals(PRODUCT_A, ((Number) item.get("product_id")).longValue());
        assertEquals(SKU_A, ((Number) item.get("sku_id")).longValue());
        assertEquals(BARCODE_A, item.get("barcode_snapshot"));
        assertTrue(String.valueOf(item.get("product_snapshot")).contains("测试运动鞋"));
    }

    @Test
    void sequenceExpandsBeyondConfiguredWidth() {
        resetSequence(9998);
        long activityId = createActivity(TENANT_A, "扩位");
        QrcodeBatch batch = generateAs(TENANT_A, activityId, SKU_A, 2, 4, "扩位批次");

        List<QrcodeUniqueCode> codes = codesOfBatches(List.of(batch.getId())).stream()
            .sorted(java.util.Comparator.comparing(QrcodeUniqueCode::getSeqNum))
            .toList();
        assertEquals(List.of("SY9999", "SY10000"), codes.stream().map(QrcodeUniqueCode::getUniqueValue).toList());
        assertEquals(List.of(9999L, 10000L), codes.stream().map(QrcodeUniqueCode::getSeqNum).toList());
    }

    @Test
    void concurrentGenerationsNeverReuseSequence() throws Exception {
        resetSequence(0);
        int threads = 4;
        List<Long> activityIds = new ArrayList<>();
        for (int index = 0; index < threads; index++) {
            String tenant = index % 2 == 0 ? TENANT_A : TENANT_B;
            activityIds.add(createActivity(tenant, "并发" + index));
        }
        TenantHelper.dynamic(TENANT_A, () -> secretService.ensureSecret(TENANT_A));
        TenantHelper.dynamic(TENANT_B, () -> secretService.ensureSecret(TENANT_B));

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Long>> futures = new ArrayList<>();
        try {
            for (int index = 0; index < threads; index++) {
                final int taskIndex = index;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    assertTrue(start.await(10, TimeUnit.SECONDS));
                    String tenant = taskIndex % 2 == 0 ? TENANT_A : TENANT_B;
                    long activityId = activityIds.get(taskIndex);
                    long skuId = taskIndex % 2 == 0 ? SKU_A : SKU_B;
                    return TenantHelper.dynamic(tenant,
                        () -> generateService.generate(tenant, 900001L,
                            body(activityId, skuId, 5, 4, "并发" + taskIndex), null).getId());
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            List<Long> batchIds = new ArrayList<>();
            for (Future<Long> future : futures) {
                batchIds.add(future.get(40, TimeUnit.SECONDS));
            }

            List<QrcodeUniqueCode> codes = codesOfBatches(batchIds);
            assertEquals(20, codes.size());
            assertEquals(20, codes.stream().map(QrcodeUniqueCode::getUniqueValue).distinct().count());
            assertEquals(20, codes.stream().map(QrcodeUniqueCode::getSeqNum).distinct().count());
            Set<Long> expectedSequences = new HashSet<>();
            for (long seq = 1; seq <= 20; seq++) {
                expectedSequences.add(seq);
            }
            assertEquals(expectedSequences, codes.stream().map(QrcodeUniqueCode::getSeqNum).collect(HashSet::new,
                HashSet::add, HashSet::addAll));
        } finally {
            start.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void legacyExcelWithUnknownBarcodeFailsOnlyThatRow() throws Exception {
        long activityId = createActivity(TENANT_A, "旧Excel失败行");
        String token = loginCsa();
        QrcodeImportRow row = new QrcodeImportRow();
        row.setBarcode("NOT-IMPORTED-BARCODE");
        row.setQuantity(2);
        row.setSeqLen(4);
        row.setBatchName("未匹配商品");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ExcelUtil.exportExcel(List.of(row), "活码导入", QrcodeImportRow.class, output);
        MockMultipartFile file = new MockMultipartFile("file", "legacy.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());

        MvcResult result = mockMvc.perform(multipart("/fawrs/qrcode/batch/import")
                .file(file)
                .param("activityId", String.valueOf(activityId))
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, root.get("code").asInt(), root.toString());
        JsonNode batch = root.at("/data/0");
        assertEquals(0, batch.get("successRows").asInt());
        assertEquals(1, batch.get("failRows").asInt());
        assertTrue(batch.get("failDetail").asText().contains("条码未匹配到已导入商品 SKU"), batch.toString());
    }

    private QrcodeBatch generateAs(String tenantId, long activityId, long skuId, int quantity, int seqLen,
                                   String batchName) {
        return TenantHelper.dynamic(tenantId, () -> generateService.generate(
            tenantId, 900001L, body(activityId, skuId, quantity, seqLen, batchName), null));
    }

    private QrcodeGenerateBody body(long activityId, long skuId, int quantity, int seqLen, String batchName) {
        QrcodeGenerateBody body = new QrcodeGenerateBody();
        body.setActivityId(activityId);
        body.setBatchName(batchName);
        QrcodeGenerateBody.Item item = new QrcodeGenerateBody.Item();
        item.setSkuId(skuId);
        item.setQuantity(quantity);
        item.setSeqLen(seqLen);
        body.setItems(List.of(item));
        return body;
    }

    private long createActivity(String tenantId, String name) {
        return TenantHelper.dynamic(tenantId, () -> {
            QrcodeActivity activity = new QrcodeActivity();
            activity.setTenantId(tenantId);
            activity.setName(name);
            activity.setStatus(QrcodeActivity.STATUS_ENABLED);
            activity.setRewardRule("{\"type\":\"fixed\",\"amountFen\":100}");
            activity.setPerUserLimit(1);
            activity.setBudgetLimitFen(0L);
            activity.setBudgetUsedFen(0L);
            activity.setCreateTime(LocalDateTime.now());
            activityMapper.insert(activity);
            return activity.getId();
        });
    }

    private List<QrcodeUniqueCode> codesOfBatches(List<Long> batchIds) {
        return TenantHelper.ignore(() -> uniqueCodeMapper.selectList(new LambdaQueryWrapper<QrcodeUniqueCode>()
            .in(QrcodeUniqueCode::getBatchId, batchIds)
            .orderByAsc(QrcodeUniqueCode::getSeqNum)));
    }

    private void resetSequence(long value) {
        jdbcTemplate.update("update qrcode_trace_sequence set current_value = ? where id = 1", value);
    }

    private String loginCsa() throws Exception {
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
