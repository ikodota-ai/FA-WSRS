package org.dromara.fawrs;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimLog;
import org.dromara.fawrs.qrcode.domain.QrcodeSecret;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeClaimLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeSecretMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.service.QrcodeSecretService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 活码域建模集成测试（M11-11.2，V14 六表）
 * 矩阵：租户隔离（活动/唯一码/密钥）/ 唯一值全表 uk / 领取成功防重 uk / 密钥生命周期（ensure 幂等/AES 落库/轮换）
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-qrcode-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-qrcode-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class QrcodeSchemaIntegrationTest {

    private static final String TENANT_A = "100001";
    private static final String TENANT_B = "100002";

    @Autowired
    private QrcodeActivityMapper activityMapper;
    @Autowired
    private QrcodeUniqueCodeMapper uniqueCodeMapper;
    @Autowired
    private QrcodeClaimLogMapper claimLogMapper;
    @Autowired
    private QrcodeSecretMapper secretMapper;
    @Autowired
    private QrcodeSecretService secretService;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("V27：SKU 发码、全局序列、批次明细和打印模板结构存在")
    void v27TraceSkuAndPrintSchemaExists() {
        Integer skuColumns = jdbcTemplate.queryForObject(
            "select count(*) from information_schema.columns "
                + "where table_schema = database() and table_name = 'qrcode_unique_code' "
                + "and column_name in ('product_id','sku_id','batch_item_id')", Integer.class);
        assertEquals(3, skuColumns, "溯源码必须关联商品、SKU 和批次明细");

        Integer tables = jdbcTemplate.queryForObject(
            "select count(*) from information_schema.tables "
                + "where table_schema = database() and table_name in "
                + "('qrcode_trace_sequence','qrcode_batch_item','qrcode_print_template')", Integer.class);
        assertEquals(3, tables, "全局发号、批次 SKU 明细和打印模板表必须存在");

        Integer globalUniqueIndex = jdbcTemplate.queryForObject(
            "select count(*) from information_schema.statistics "
                + "where table_schema = database() and table_name = 'qrcode_unique_code' "
                + "and index_name = 'uk_quc_value' and non_unique = 0", Integer.class);
        assertEquals(1, globalUniqueIndex, "溯源码全平台唯一索引必须保留");
    }

    @Test
    @DisplayName("V31：企业单件码、可选领奖和批次码类型结构存在")
    void v31ItemCodeSchemaExists() {
        Integer itemColumns = jdbcTemplate.queryForObject(
            "select count(*) from information_schema.columns "
                + "where table_schema = database() and table_name = 'qrcode_unique_code' "
                + "and column_name in ('item_code','item_seq_num','item_seq_len')", Integer.class);
        assertEquals(3, itemColumns, "码表必须保存企业单件码和独立序号");

        Integer batchColumns = jdbcTemplate.queryForObject(
            "select count(*) from information_schema.columns "
                + "where table_schema = database() and table_name = 'qrcode_batch' "
                + "and column_name in ('trace_enabled','item_enabled')", Integer.class);
        assertEquals(2, batchColumns, "批次必须记录溯源码和单件码开关");

        Integer claimEnabled = jdbcTemplate.queryForObject(
            "select count(*) from information_schema.columns "
                + "where table_schema = database() and table_name = 'qrcode_activity' "
                + "and column_name = 'claim_enabled'", Integer.class);
        assertEquals(1, claimEnabled, "活动必须支持关闭领奖");

        String uniqueValueNullable = jdbcTemplate.queryForObject(
            "select is_nullable from information_schema.columns "
                + "where table_schema = database() and table_name = 'qrcode_unique_code' "
                + "and column_name = 'unique_value'", String.class);
        assertEquals("YES", uniqueValueNullable, "仅单件码记录的溯源码必须允许为空");

        Integer tenantItemUnique = jdbcTemplate.queryForObject(
            "select count(distinct index_name) from information_schema.statistics "
                + "where table_schema = database() and table_name = 'qrcode_unique_code' "
                + "and index_name = 'uk_quc_tenant_item' and non_unique = 0", Integer.class);
        assertEquals(1, tenantItemUnique, "单件码必须在企业内唯一");

        Integer sequenceTable = jdbcTemplate.queryForObject(
            "select count(*) from information_schema.tables "
                + "where table_schema = database() and table_name = 'qrcode_item_sequence'", Integer.class);
        assertEquals(1, sequenceTable, "企业+条码发号表必须存在");
    }

    private QrcodeUniqueCode newCode(String tenantId, String uniqueValue, long seqNum) {
        QrcodeUniqueCode code = new QrcodeUniqueCode();
        code.setTenantId(tenantId);
        code.setUniqueValue(uniqueValue);
        code.setBarcode("6901234567890");
        code.setSeqNum(seqNum);
        code.setSeqLen(4);
        code.setActivityId(1L);
        code.setBatchId(1L);
        code.setStatus(QrcodeUniqueCode.STATUS_UNREPORTED);
        code.setCreateTime(LocalDateTime.now());
        return code;
    }

    @Test
    @DisplayName("V32：奖项库存表和订单/记录奖项快照字段存在")
    void v32PrizePoolSchemaExists() {
        Integer tableCount = jdbcTemplate.queryForObject(
            "select count(*) from information_schema.tables "
                + "where table_schema = database() and table_name = 'qrcode_prize'", Integer.class);
        assertEquals(1, tableCount, "奖项库存表必须存在");

        Integer orderColumns = jdbcTemplate.queryForObject(
            "select count(*) from information_schema.columns "
                + "where table_schema = database() and table_name = 'qrcode_payment_order' "
                + "and column_name in ('prize_id','prize_name')", Integer.class);
        assertEquals(2, orderColumns, "支付单必须保存奖项快照");

        Integer logColumns = jdbcTemplate.queryForObject(
            "select count(*) from information_schema.columns "
                + "where table_schema = database() and table_name = 'qrcode_claim_log' "
                + "and column_name in ('prize_id','prize_name')", Integer.class);
        assertEquals(2, logColumns, "领取记录必须保存奖项快照");
    }

    @Test
    @DisplayName("租户隔离：活动/唯一码按租户上下文过滤，互不可见")
    void tenantIsolation() {
        Long activityId = TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeActivity activity = new QrcodeActivity();
            activity.setTenantId(TENANT_A);
            activity.setName("测试活动A");
            activity.setStatus(QrcodeActivity.STATUS_ENABLED);
            activity.setRewardRule("{\"type\":\"fixed\",\"amountFen\":100}");
            activity.setPerUserLimit(1);
            activity.setBudgetLimitFen(0L);
            activity.setBudgetUsedFen(0L);
            activity.setCreateTime(LocalDateTime.now());
            activityMapper.insert(activity);
            uniqueCodeMapper.insert(newCode(TENANT_A, "6901234567890" + "0001", 1L));
            return activity.getId();
        });

        TenantHelper.dynamic(TENANT_B, () -> {
            assertEquals(0, activityMapper.selectCount(null), "B 不可见 A 的活动");
            assertEquals(0, uniqueCodeMapper.selectCount(null), "B 不可见 A 的唯一码");
        });
        TenantHelper.dynamic(TENANT_A, () -> {
            assertEquals(1, activityMapper.selectCount(null), "A 可见自己的活动");
            assertEquals(1, uniqueCodeMapper.selectCount(null), "A 可见自己的唯一码");
            QrcodeActivity hit = activityMapper.selectById(activityId);
            assertEquals("测试活动A", hit.getName());
            assertEquals("{\"type\":\"fixed\",\"amountFen\":100}", hit.getRewardRule());
        });
    }

    @Test
    @DisplayName("唯一值全表 uk：跨租户同值插入被拒（防伪锚点）")
    void uniqueValueGlobalUk() {
        TenantHelper.ignore(() -> {
            uniqueCodeMapper.insert(newCode(TENANT_A, "BCODE00001", 1L));
            assertThrows(DuplicateKeyException.class,
                () -> uniqueCodeMapper.insert(newCode(TENANT_B, "BCODE00001", 1L)),
                "全表 uk：第二租户同值应冲突");
            assertEquals(1, uniqueCodeMapper.selectCount(null), "仅首行落库");
        });
    }

    @Test
    @DisplayName("领取防重：同码成功态仅一条；失败行可多条（success_uk 应用层键）")
    void claimSuccessUk() {
        TenantHelper.ignore(() -> {
            QrcodeClaimLog success = newClaim("VOK0001", QrcodeClaimLog.STATUS_SUCCESS, "VOK0001", null);
            claimLogMapper.insert(success);
            assertThrows(DuplicateKeyException.class,
                () -> claimLogMapper.insert(newClaim("VOK0001", QrcodeClaimLog.STATUS_SUCCESS, "VOK0001", null)),
                "同码第二条成功记录应被 uk 拒绝");
            claimLogMapper.insert(newClaim("VOK0001", QrcodeClaimLog.STATUS_FAIL, "F-random-1", "余额不足"));
            claimLogMapper.insert(newClaim("VOK0001", QrcodeClaimLog.STATUS_FAIL, "F-random-2", "通道超时"));
            assertEquals(3, claimLogMapper.selectCount(null), "1 成功 + 2 失败共存");
        });
    }

    private QrcodeClaimLog newClaim(String uniqueValue, String status, String successUk, String failReason) {
        QrcodeClaimLog log = new QrcodeClaimLog();
        log.setTenantId(TENANT_A);
        log.setCodeId(1L);
        log.setUniqueValue(uniqueValue);
        log.setActivityId(1L);
        log.setExternalUserid("wm****user");
        log.setAmountFen(100);
        log.setChannel(QrcodeClaimLog.CHANNEL_MOCK);
        log.setStatus(status);
        log.setFailReason(failReason);
        log.setSuccessUk(successUk);
        log.setCreateTime(LocalDateTime.now());
        return log;
    }

    @Test
    @DisplayName("密钥生命周期：ensure 幂等 / AES 落库无明文 / 轮换 version+1 且明文不同 / 租户隔离")
    void secretLifecycle() {
        String first = TenantHelper.dynamic(TENANT_A, () -> {
            String s1 = secretService.ensureSecret(TENANT_A);
            String s2 = secretService.ensureSecret(TENANT_A);
            assertEquals(s1, s2, "ensure 幂等");
            assertEquals(32, s1.length(), "32 位随机密钥");
            return s1;
        });

        TenantHelper.ignore(() -> {
            QrcodeSecret row = secretMapper.selectOne(new LambdaQueryWrapper<QrcodeSecret>()
                .eq(QrcodeSecret::getTenantId, TENANT_A));
            assertNotEquals(first, row.getSecretEnc(), "落库为密文");
            assertTrue(!row.getSecretEnc().contains(first), "密文不含明文");
            assertEquals(1, row.getVersion());
        });

        String rotated = TenantHelper.dynamic(TENANT_A, () -> {
            String s = secretService.rotate(TENANT_A);
            assertEquals(s, secretService.secretOf(TENANT_A), "轮换后读取一致");
            return s;
        });
        assertNotEquals(first, rotated, "轮换后密钥更换");
        TenantHelper.ignore(() -> {
            QrcodeSecret row = secretMapper.selectOne(new LambdaQueryWrapper<QrcodeSecret>()
                .eq(QrcodeSecret::getTenantId, TENANT_A));
            assertEquals(2, row.getVersion(), "版本+1");
        });

        TenantHelper.dynamic(TENANT_B, () -> {
            assertEquals(0, secretMapper.selectCount(null), "B 不可见 A 的密钥");
        });
    }
}
