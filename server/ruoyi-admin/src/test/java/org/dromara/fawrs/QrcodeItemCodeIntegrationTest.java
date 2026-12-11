package org.dromara.fawrs;

import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeBatch;
import org.dromara.fawrs.qrcode.dto.QrcodeGenerateBody;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.service.QrcodeActivityService;
import org.dromara.fawrs.qrcode.service.QrcodeExportService;
import org.dromara.fawrs.qrcode.service.QrcodeGenerateService;
import org.dromara.fawrs.qrcode.service.QrcodeSecretService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;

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

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-qrreport-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-qrreport-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class QrcodeItemCodeIntegrationTest {

    private static final String TENANT_A = "100001";
    private static final String TENANT_B = "100002";

    @Autowired
    private QrcodeActivityMapper activityMapper;
    @Autowired
    private QrcodeGenerateService generateService;
    @Autowired
    private QrcodeActivityService activityService;
    @Autowired
    private QrcodeExportService exportService;
    @Autowired
    private QrcodeSecretService secretService;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void legacyRequestStillGeneratesTraceOnly() {
        long activityId = createActivity(TENANT_A);
        QrcodeBatch batch = generate(TENANT_A, activityId, 900001L, 1, null, null, null);

        Map<String, Object> row = codeRow(batch.getId());
        assertEquals("SY0001", row.get("unique_value"));
        assertNull(row.get("item_code"));
        assertEquals("1", row.get("trace_enabled"));
        assertEquals("0", row.get("item_enabled"));
    }

    @Test
    void itemOnlyGenerationLeavesTraceFieldsNullAndDoesNotUseGlobalSequence() {
        long activityId = createActivity(TENANT_A);
        long before = globalSequence();
        QrcodeBatch batch = generate(TENANT_A, activityId, 900001L, 2, false, true, null);

        List<Map<String, Object>> rows = codeRows(batch.getId());
        assertEquals(2, rows.size());
        for (Map<String, Object> row : rows) {
            assertNull(row.get("unique_value"));
            assertNull(row.get("seq_num"));
            assertNull(row.get("seq_len"));
        }
        assertEquals("690000000001-0001", rows.get(0).get("item_code"));
        assertEquals("690000000001-0002", rows.get(1).get("item_code"));
        assertEquals(before, globalSequence());
        assertEquals(2, jdbcTemplate.queryForObject(
            "select total_quantity from qrcode_batch where id = ?", Integer.class, batch.getId()));
    }

    @Test
    void bothCodesShareOneItemRowAndUseCustomTracePrefix() {
        long activityId = createActivity(TENANT_A);
        QrcodeBatch batch = generate(TENANT_A, activityId, 900001L, 2, true, true, "bx");

        List<Map<String, Object>> rows = codeRows(batch.getId());
        assertEquals(2, rows.size());
        assertEquals("BX-0001", rows.get(0).get("unique_value"));
        assertEquals("BX-0002", rows.get(1).get("unique_value"));
        assertEquals("690000000001-0001", rows.get(0).get("item_code"));
        assertEquals(1L, rows.get(0).get("item_seq_num"));
        assertEquals("1", rows.get(0).get("trace_enabled"));
        assertEquals("1", rows.get(0).get("item_enabled"));
    }

    @Test
    void itemSequenceContinuesWithinTenantBarcodeAndRestartsAcrossTenants() {
        long activityA1 = createActivity(TENANT_A);
        long activityA2 = createActivity(TENANT_A);
        long activityB = createActivity(TENANT_B);

        QrcodeBatch first = generate(TENANT_A, activityA1, 900001L, 1, false, true, null);
        QrcodeBatch second = generate(TENANT_A, activityA2, 900001L, 1, false, true, null);
        QrcodeBatch foreign = generate(TENANT_B, activityB, 900003L, 1, false, true, null);

        assertEquals("690000000001-0001", codeRow(first.getId()).get("item_code"));
        assertEquals("690000000001-0002", codeRow(second.getId()).get("item_code"));
        assertEquals("690000000001-0001", codeRow(foreign.getId()).get("item_code"));
    }

    @Test
    void claimDisabledActivityCanBeCreatedEditedAndEnabledWithoutRewardRuleOrTimeWindow() {
        QrcodeActivity body = new QrcodeActivity();
        body.setName("纯溯源生产批次");
        body.setClaimEnabled("0");
        body.setRewardRule(null);
        body.setClaimStartTime(null);
        body.setClaimEndTime(null);

        try (var login = mockStatic(LoginHelper.class)) {
            when(LoginHelper.getTenantId()).thenReturn(TENANT_A);
            when(LoginHelper.getUserId()).thenReturn(900001L);
            Long activityId = TenantHelper.dynamic(TENANT_A, () -> activityService.create(body));

            body.setName("纯溯源生产批次-改");
            TenantHelper.dynamic(TENANT_A, () -> activityService.edit(activityId, body));
            TenantHelper.dynamic(TENANT_A, () -> activityService.changeStatus(activityId, QrcodeActivity.STATUS_ENABLED));

            Map<String, Object> row = jdbcTemplate.queryForMap(
                "select claim_enabled, reward_rule, claim_start_time, claim_end_time, status "
                    + "from qrcode_activity where id = ?", activityId);
            assertEquals("0", row.get("claim_enabled"));
            assertNull(row.get("reward_rule"));
            assertNull(row.get("claim_start_time"));
            assertNull(row.get("claim_end_time"));
            assertEquals(QrcodeActivity.STATUS_ENABLED, row.get("status"));
        }
    }

    @Test
    void claimEnabledActivityStillRequiresRewardRuleAndEnableTimeWindow() {
        QrcodeActivity body = new QrcodeActivity();
        body.setName("必须配置领奖");
        body.setClaimEnabled("1");
        body.setRewardRule(null);
        assertThrows(Exception.class, () -> activityService.create(body));

        long activityId = TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeActivity activity = new QrcodeActivity();
            activity.setTenantId(TENANT_A);
            activity.setName("缺少时间窗");
            activity.setStatus(QrcodeActivity.STATUS_DRAFT);
            activity.setClaimEnabled("1");
            activity.setRewardRule("{\"type\":\"fixed\",\"amountFen\":100}");
            activity.setPerUserLimit(1);
            activity.setBudgetLimitFen(0L);
            activity.setBudgetUsedFen(0L);
            activity.setCreateTime(LocalDateTime.now());
            activityMapper.insert(activity);
            return activity.getId();
        });
        assertThrows(Exception.class, () -> TenantHelper.dynamic(TENANT_A,
            () -> activityService.changeStatus(activityId, QrcodeActivity.STATUS_ENABLED)));
    }

    @Test
    void itemOnlyBatchExcelContainsItemCodeAndQrZipIsRejected() throws Exception {
        long activityId = createActivity(TENANT_A);
        QrcodeBatch batch = generate(TENANT_A, activityId, 900001L, 1, false, true, null);

        MockHttpServletResponse response = new MockHttpServletResponse();
        exportService.exportCodes(batch.getId(), response);
        try (var workbook = WorkbookFactory.create(new java.io.ByteArrayInputStream(response.getContentAsByteArray()))) {
            var sheet = workbook.getSheetAt(0);
            var header = sheet.getRow(0);
            int itemCodeColumn = -1;
            for (int index = 0; index < header.getLastCellNum(); index++) {
                if ("单件码".equals(header.getCell(index).getStringCellValue())) {
                    itemCodeColumn = index;
                }
            }
            assertTrue(itemCodeColumn >= 0, "批次码值 Excel 必须包含单件码列");
            assertEquals("690000000001-0001", sheet.getRow(1).getCell(itemCodeColumn).getStringCellValue());
        }

        ServiceException error = assertThrows(ServiceException.class,
            () -> exportService.downloadQrZip(batch.getId(), new MockHttpServletResponse()));
        assertTrue(error.getMessage().contains("未生成溯源码"));
    }

    @Test
    void manualGenerationAllowsOnlyOneBatchPerActivityAndDefaultsBatchNameToActivity() {
        long activityId = createActivity(TENANT_A);

        QrcodeBatch first = generate(TENANT_A, activityId, 900001L, 1, false, true, null, null);
        assertEquals("单件码测试批次", first.getBatchName());

        ServiceException error = assertThrows(ServiceException.class,
            () -> generate(TENANT_A, activityId, 900001L, 1, false, true, null, null));
        assertTrue(error.getMessage().contains("一个活动只能生成一个批次"), error.getMessage());
        assertEquals(1, jdbcTemplate.queryForObject(
            "select count(*) from qrcode_batch where activity_id = ?", Integer.class, activityId));
    }

    @Test
    void concurrentItemGenerationNeverReusesItemSequence() throws Exception {
        int threads = 4;
        int quantityPerThread = 5;
        List<Long> activityIds = new ArrayList<>();
        for (int index = 0; index < threads; index++) {
            activityIds.add(createActivity(TENANT_A));
        }
        TenantHelper.dynamic(TENANT_A, () -> secretService.ensureSecret(TENANT_A));

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Long>> futures = new ArrayList<>();
        try {
            for (int index = 0; index < threads; index++) {
                long activityId = activityIds.get(index);
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    assertTrue(start.await(10, TimeUnit.SECONDS));
                    return generate(TENANT_A, activityId, 900001L, quantityPerThread,
                        false, true, null).getId();
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();

            Set<Long> sequences = new HashSet<>();
            Set<String> itemCodes = new HashSet<>();
            for (Future<Long> future : futures) {
                long batchId = future.get(60, TimeUnit.SECONDS);
                for (Map<String, Object> row : codeRows(batchId)) {
                    sequences.add(((Number) row.get("item_seq_num")).longValue());
                    itemCodes.add(String.valueOf(row.get("item_code")));
                }
            }
            assertEquals(threads * quantityPerThread, sequences.size());
            assertEquals(threads * quantityPerThread, itemCodes.size());
            for (long sequence = 1; sequence <= threads * quantityPerThread; sequence++) {
                assertTrue(sequences.contains(sequence), "缺少单件序号 " + sequence);
            }
        } finally {
            start.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void failedGenerationRollsBackBatchCodesAndAllocatedSequences() {
        jdbcTemplate.update("update qrcode_trace_sequence set current_value = 0 where id = 1");
        long blockerActivityId = createActivity(TENANT_A);
        jdbcTemplate.update("insert into qrcode_unique_code "
                + "(tenant_id, unique_value, barcode, activity_id, batch_id, status, create_time) "
                + "values (?, 'SY0001', '690000000001', ?, 0, '0', now())",
            TENANT_A, blockerActivityId);
        long activityId = createActivity(TENANT_A);

        assertThrows(ServiceException.class,
            () -> generate(TENANT_A, activityId, 900001L, 1, true, true, null));

        assertEquals(0L, globalSequence());
        assertEquals(0, jdbcTemplate.queryForObject(
            "select count(*) from qrcode_item_sequence where tenant_id = ? and barcode = '690000000001'",
            Integer.class, TENANT_A));
        assertEquals(0, jdbcTemplate.queryForObject(
            "select count(*) from qrcode_batch where activity_id = ?", Integer.class, activityId));
        assertEquals(0, jdbcTemplate.queryForObject(
            "select count(*) from qrcode_batch_item where activity_id = ?", Integer.class, activityId));
        assertEquals(0, jdbcTemplate.queryForObject(
            "select count(*) from qrcode_unique_code where activity_id = ? and batch_id <> 0",
            Integer.class, activityId));
    }

    private long createActivity(String tenantId) {
        return TenantHelper.dynamic(tenantId, () -> {
            QrcodeActivity activity = new QrcodeActivity();
            activity.setTenantId(tenantId);
            activity.setName("单件码测试批次");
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

    private QrcodeBatch generate(String tenantId, long activityId, long skuId, int quantity,
                                Boolean traceEnabled, Boolean itemEnabled, String prefix) {
        return generate(tenantId, activityId, skuId, quantity, traceEnabled, itemEnabled, prefix,
            "单件码测试批次");
    }

    private QrcodeBatch generate(String tenantId, long activityId, long skuId, int quantity,
                                Boolean traceEnabled, Boolean itemEnabled, String prefix, String batchName) {
        QrcodeGenerateBody body = new QrcodeGenerateBody();
        body.setActivityId(activityId);
        body.setBatchName(batchName);
        body.setTraceEnabled(traceEnabled);
        body.setItemEnabled(itemEnabled);
        body.setTracePrefix(prefix);
        QrcodeGenerateBody.Item item = new QrcodeGenerateBody.Item();
        item.setSkuId(skuId);
        item.setQuantity(quantity);
        item.setSeqLen(4);
        body.setItems(List.of(item));
        return TenantHelper.dynamic(tenantId,
            () -> generateService.generate(tenantId, 900001L, body, null));
    }

    private Map<String, Object> codeRow(long batchId) {
        return codeRows(batchId).get(0);
    }

    private List<Map<String, Object>> codeRows(long batchId) {
        return jdbcTemplate.queryForList(
            "select c.unique_value, c.seq_num, c.seq_len, c.item_code, c.item_seq_num, "
                + "b.trace_enabled, b.item_enabled from qrcode_unique_code c "
                + "join qrcode_batch b on b.id = c.batch_id "
                + "where c.batch_id = ? order by c.id", batchId);
    }

    private long globalSequence() {
        return jdbcTemplate.queryForObject("select current_value from qrcode_trace_sequence where id = 1",
            Long.class);
    }
}
