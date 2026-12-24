package org.dromara.fawrs;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimLog;
import org.dromara.fawrs.qrcode.domain.QrcodeScanLog;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeClaimLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeScanLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper;
import org.dromara.fawrs.qrcode.service.QrcodeSignService;
import org.dromara.fawrs.qrcode.service.QrcodeLandingService;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 领奖落地 H5 集成测试（M11-11.5，PRD §18.7）
 * 矩阵：落地页（溯源/状态文案/首次查询提示/防伪）→ Mock 加企微绑定 → 领奖页预检 →
 * 领取（绑定前置+四重校验+Mock 发放+翻已领奖+claim_log）→ 重复领取/未绑定/超限/窗外/预算 拒绝文案
 * <p>种子：企业A(100001) 门店S001；商品 690000000001=199元</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-qrreport-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-qrreport-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class QrcodeClaimIntegrationTest {

    private static final String CLIENT_ID = "fawrsapp";
    private static final String TENANT_A = "100001";
    private static final String BARCODE1 = "690000000001";
    private static final long ACTIVITY_ID = 900001L;
    private static final Pattern UID_PATTERN = Pattern.compile("uid=(wmock[a-z0-9]+)");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private QrcodeUniqueCodeMapper uniqueCodeMapper;
    @Autowired
    private QrcodeActivityMapper activityMapper;
    @Autowired
    private QrcodeScanLogMapper scanLogMapper;
    @Autowired
    private QrcodeClaimLogMapper claimLogMapper;
    @Autowired
    private QrcodeWeworkBindMapper weworkBindMapper;
    @Autowired
    private QrcodeSignService signService;
    @Autowired
    private QrcodeLandingService landingService;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    // ---------- 基础工具 ----------

    private String loginStore() throws Exception {
        MvcResult result = mockMvc.perform(post("/store-api/auth/login")
                .header("clientid", CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identity\":\"store\",\"code\":\"S001\",\"password\":\"123456\"}"
                    .getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = readJson(result);
        assertEquals(200, root.get("code").asInt(), "登录失败：" + root);
        return root.at("/data/access_token").asText();
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String htmlGet(String url) throws Exception {
        MvcResult result = mockMvc.perform(get(url).header("clientid", CLIENT_ID))
            .andExpect(status().isOk()).andReturn();
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String htmlPost(String url, String c, String s, String uid) throws Exception {
        MvcResult result = mockMvc.perform(post(url)
                .header("clientid", CLIENT_ID)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("c", c).param("s", s).param("uid", uid))
            .andExpect(status().isOk()).andReturn();
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    /** 造活动（默认：启用/全年窗/fixed 100 分/历史限领值 1/预算 0 不限） */
    private void seedActivity() {
        seedActivity(LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(30), 0L);
    }

    private void seedActivity(LocalDateTime start, LocalDateTime end, long budgetLimitFen) {
        TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeActivity activity = new QrcodeActivity();
            activity.setId(ACTIVITY_ID);
            activity.setTenantId(TENANT_A);
            activity.setName("测试扫码领红包");
            activity.setStatus(QrcodeActivity.STATUS_ENABLED);
            activity.setClaimStartTime(start);
            activity.setClaimEndTime(end);
            activity.setRewardRule("{\"type\":\"fixed\",\"amountFen\":100}");
            activity.setPerUserLimit(1);
            activity.setBudgetLimitFen(budgetLimitFen);
            activity.setBudgetUsedFen(0L);
            activity.setTraceConfig("{\"brand\":true,\"merchant\":true,\"store\":true,\"reportTime\":true}");
            activity.setDelFlag("0");
            activity.setCreateTime(LocalDateTime.now());
            activityMapper.insert(activity);
        });
    }

    private void seedCode(String uniqueValue, String status) {
        TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeUniqueCode code = new QrcodeUniqueCode();
            code.setTenantId(TENANT_A);
            code.setUniqueValue(uniqueValue);
            code.setBarcode(BARCODE1);
            code.setSeqNum(1L);
            code.setSeqLen(4);
            code.setActivityId(ACTIVITY_ID);
            code.setBatchId(900001L);
            code.setStatus(status);
            code.setCreateTime(LocalDateTime.now());
            uniqueCodeMapper.insert(code);
        });
    }

    /** 门店提交使码翻「已上报」（含 report_order_no → 溯源商家/门店） */
    private void reportCode(String uniqueValue) throws Exception {
        String token = loginStore();
        MvcResult result = mockMvc.perform(post("/store-api/sale/submit")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"requestId\":\"claim-req-" + uniqueValue + "\",\"items\":[{\"barcode\":\"" + BARCODE1
                    + "\",\"qty\":1,\"uniqueValues\":[\"" + uniqueValue + "\"]}]}").getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        assertEquals(200, readJson(result).get("code").asInt(), "上报失败：" + readJson(result));
    }

    private String signOf(String uniqueValue) {
        return TenantHelper.dynamic(TENANT_A, () -> signService.sign(TENANT_A, uniqueValue, ACTIVITY_ID));
    }

    private QrcodeUniqueCode codeOf(String uniqueValue) {
        return TenantHelper.dynamic(TENANT_A, () -> uniqueCodeMapper.selectOne(new LambdaQueryWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getUniqueValue, uniqueValue)));
    }

    private List<QrcodeClaimLog> claimLogs() {
        return TenantHelper.dynamic(TENANT_A, () -> claimLogMapper.selectList(new LambdaQueryWrapper<QrcodeClaimLog>()
            .orderByAsc(QrcodeClaimLog::getId)));
    }

    private void bind(String uniqueValue, String uid) {
        TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeWeworkBind bind = new QrcodeWeworkBind();
            bind.setTenantId(TENANT_A);
            bind.setCodeId(codeOf(uniqueValue).getId());
            bind.setUniqueValue(uniqueValue);
            bind.setExternalUserid(uid);
            bind.setCreateTime(LocalDateTime.now());
            weworkBindMapper.insert(bind);
        });
    }

    // ---------- 用例 ----------

    @Test
    @DisplayName("全链路：落地页溯源→Mock加企微→领奖页→领取成功翻已领奖→重复领取拦截")
    void fullClaimFlow() throws Exception {
        seedActivity();
        seedCode(BARCODE1 + "0001", QrcodeUniqueCode.STATUS_UNREPORTED);
        reportCode(BARCODE1 + "0001");
        String s = signOf(BARCODE1 + "0001");

        // 落地页：溯源展示（商家/门店/上报时间/首次查询）+ 引导加企微
        String landing = htmlGet("/fawrs/qrcode/r?c=" + BARCODE1 + "0001&s=" + s);
        assertTrue(landing.contains("正品溯源验证通过"), landing);
        assertTrue(landing.contains("所属商家：测试商家A1"), landing);
        assertTrue(landing.contains("销售门店：测试门店A1"), landing);
        assertTrue(landing.contains("销售登记时间："), landing);
        assertTrue(landing.contains("系统溯源码：" + BARCODE1 + "0001"), landing);
        assertTrue(landing.contains("货号：KX001"), landing);
        assertTrue(landing.contains("品名：测试运动鞋"), landing);
        assertTrue(landing.contains("颜色：黑色"), landing);
        assertTrue(landing.contains("尺码：40码"), landing);
        assertTrue(landing.contains("厂家商品条码：" + BARCODE1), landing);
        assertTrue(landing.contains("吊牌价：199.00 元"), landing);
        assertTrue(landing.contains("本码首次查询"), landing);
        assertTrue(landing.contains("/fawrs/qrcode/wework/mock-add"), landing);

        // 第二次落地：查询次数提示
        String again = htmlGet("/fawrs/qrcode/r?c=" + BARCODE1 + "0001&s=" + s);
        assertTrue(again.contains("本码已被查询 2 次"), again);

        // Mock 加企微：绑定 + 欢迎语领奖链接（含 uid）
        String mockAdd = htmlGet("/fawrs/qrcode/wework/mock-add?c=" + BARCODE1 + "0001&s=" + s);
        assertTrue(mockAdd.contains("已添加企业微信"), mockAdd);
        Matcher matcher = UID_PATTERN.matcher(mockAdd);
        assertTrue(matcher.find(), "欢迎语链接含 uid：" + mockAdd);
        String uid = matcher.group(1);
        TenantHelper.dynamic(TENANT_A, () ->
            assertEquals(1, weworkBindMapper.selectCount(new LambdaQueryWrapper<QrcodeWeworkBind>()
                .eq(QrcodeWeworkBind::getExternalUserid, uid)).intValue(), "绑定落库"));

        // 领奖页：预检通过给领取按钮
        String claimPage = htmlGet("/fawrs/qrcode/claim?c=" + BARCODE1 + "0001&s=" + s + "&uid=" + uid);
        assertTrue(claimPage.contains("恭喜获得现金红包 1.00 元"), claimPage);
        assertTrue(claimPage.contains("立即领取"), claimPage);

        // 领取：Mock 发放成功，码翻「已领奖」
        String done = htmlPost("/fawrs/qrcode/claim/do", BARCODE1 + "0001", s, uid);
        assertTrue(done.contains("领取成功 1.00 元"), done);
        QrcodeUniqueCode claimed = codeOf(BARCODE1 + "0001");
        assertEquals(QrcodeUniqueCode.STATUS_CLAIMED, claimed.getStatus());
        assertEquals(100, claimed.getClaimAmount().intValue());
        assertNotNull(claimed.getClaimTime());
        List<QrcodeClaimLog> logs = claimLogs();
        assertEquals(1, logs.size());
        assertEquals(QrcodeClaimLog.STATUS_SUCCESS, logs.get(0).getStatus());
        assertEquals(QrcodeClaimLog.CHANNEL_MOCK, logs.get(0).getChannel());
        assertEquals(BARCODE1 + "0001", logs.get(0).getSuccessUk(), "成功防重键=唯一值");
        assertTrue(logs.get(0).getChannelOrderNo().startsWith("MOCK"));

        // 重复领取：已领奖文案 + 失败留痕（成功仍仅一条）
        String dup = htmlPost("/fawrs/qrcode/claim/do", BARCODE1 + "0001", s, uid);
        assertTrue(dup.contains("谨防假冒"), dup);
        assertEquals(2, claimLogs().size(), "失败留痕第二条");
        assertEquals(1, claimLogs().stream().filter(l -> QrcodeClaimLog.STATUS_SUCCESS.equals(l.getStatus())).count(),
            "成功仍仅一条");

        // 已领奖落地页：已于 X 领取
        String after = htmlGet("/fawrs/qrcode/r?c=" + BARCODE1 + "0001&s=" + s);
        assertTrue(after.contains("该奖励已于"), after);
    }

    @Test
    @DisplayName("关闭领奖：已上报码也只展示溯源，不出现加微或领取动作")
    void claimDisabledShowsTraceOnly() throws Exception {
        seedActivity();
        jdbcTemplate.update("update qrcode_activity set claim_enabled = '0', reward_rule = null where id = ?",
            ACTIVITY_ID);
        seedCode("SY0001", QrcodeUniqueCode.STATUS_REPORTED);

        String html = htmlGet("/fawrs/qrcode/r?c=SY0001&s=" + signOf("SY0001"));

        assertTrue(html.contains("本码首次查询"));
        assertFalse(html.contains("/mock-add"));
        assertFalse(html.contains("添加企业微信领取现金奖励"));
        assertFalse(html.contains("立即领取"));
        assertThrows(IllegalArgumentException.class,
            () -> landingService.mockBind("SY0001", signOf("SY0001")));
        assertEquals(0, jdbcTemplate.queryForObject("select count(*) from qrcode_add_intent", Integer.class));
        assertEquals(0, jdbcTemplate.queryForObject("select count(*) from qrcode_wework_bind", Integer.class));
        assertEquals(0, jdbcTemplate.queryForObject("select count(*) from qrcode_payment_order", Integer.class));
    }

    @Test
    @DisplayName("落地页防伪与状态：篡改 sign→谨防假冒+异常留痕；未上报→可先加微等待销售登记")
    void landingGuard() throws Exception {
        seedActivity();
        seedCode(BARCODE1 + "0001", QrcodeUniqueCode.STATUS_UNREPORTED);
        String s = signOf(BARCODE1 + "0001");

        String forged = htmlGet("/fawrs/qrcode/r?c=" + BARCODE1 + "0001&s=0000000000000000");
        assertTrue(forged.contains("无法验证的二维码，谨防假冒"), forged);

        String unreported = htmlGet("/fawrs/qrcode/r?c=" + BARCODE1 + "0001&s=" + s);
        assertTrue(unreported.contains("添加企业微信，等待销售登记"), unreported);
        assertTrue(unreported.contains("门店登记销售后，再次扫码即可领取奖励"), unreported);

        TenantHelper.dynamic(TENANT_A, () -> {
            List<QrcodeScanLog> logs = scanLogMapper.selectList(new LambdaQueryWrapper<QrcodeScanLog>()
                .eq(QrcodeScanLog::getScene, QrcodeScanLog.SCENE_CLAIM).orderByAsc(QrcodeScanLog::getId));
            assertEquals(2, logs.size());
            assertEquals(QrcodeScanLog.RESULT_ABNORMAL, logs.get(0).getResult());
            assertEquals("anonymous", logs.get(0).getScannerType());
            assertEquals(QrcodeScanLog.RESULT_NORMAL, logs.get(1).getResult());
        });
    }

    @Test
    @DisplayName("发放中落地页不引导重复加微或重复领取")
    void processingOrderShowsPendingState() throws Exception {
        seedActivity();
        String uniqueValue = BARCODE1 + "0001";
        seedCode(uniqueValue, QrcodeUniqueCode.STATUS_UNREPORTED);
        reportCode(uniqueValue);
        jdbcTemplate.update("insert into qrcode_payment_order (tenant_id, code_id, unique_value, activity_id, bind_id, "
            + "user_hash, mch_billno, amount_fen, channel, status, query_count, create_time, update_time) "
            + "values ('100001', ?, ?, ?, 0, repeat('a', 64), ?, 100, 'mock', 'UNKNOWN', 1, now(), now())",
            codeOf(uniqueValue).getId(), uniqueValue, ACTIVITY_ID,
            "1600000001202612060000009001");

        String landing = htmlGet("/fawrs/qrcode/r?c=" + uniqueValue
            + "&s=" + signOf(uniqueValue));

        assertTrue(landing.contains("发放处理中"), landing);
        assertFalse(landing.contains("添加企业微信领取"), landing);
        assertFalse(landing.contains("立即领取"), landing);

        bind(uniqueValue, "wmockprocessing");
        String claimPage = htmlGet("/fawrs/qrcode/claim?c=" + uniqueValue + "&s="
            + signOf(uniqueValue) + "&uid=wmockprocessing");
        assertTrue(claimPage.contains("发放处理中"), claimPage);
        assertFalse(claimPage.contains("立即领取"), claimPage);
    }

    @Test
    @DisplayName("历史上报：退货清空当前归属后仍展示最近一次门店与时间")
    void returnedCodeKeepsHistoricalStoreTrace() throws Exception {
        seedActivity();
        String uniqueValue = BARCODE1 + "0001";
        seedCode(uniqueValue, QrcodeUniqueCode.STATUS_UNREPORTED);
        reportCode(uniqueValue);
        jdbcTemplate.update("update sale_order set status = 'voided' where order_no = "
            + "(select report_order_no from qrcode_unique_code where unique_value = ?)", uniqueValue);
        jdbcTemplate.update("update qrcode_unique_code set status = '0', report_order_no = null, "
            + "report_time = null where unique_value = ?", uniqueValue);

        String landing = htmlGet("/fawrs/qrcode/r?c=" + uniqueValue + "&s=" + signOf(uniqueValue));

        assertTrue(landing.contains("历史上报门店：测试门店A1"), landing);
        assertTrue(landing.contains("历史上报时间："), landing);
    }

    @Test
    @DisplayName("发码快照：商品后续改名仍按批次快照展示")
    void batchProductSnapshotIsPreferred() throws Exception {
        seedActivity();
        String uniqueValue = BARCODE1 + "0001";
        seedCode(uniqueValue, QrcodeUniqueCode.STATUS_UNREPORTED);
        jdbcTemplate.update("insert into qrcode_batch_item (id, tenant_id, batch_id, activity_id, product_id, sku_id, "
            + "barcode_snapshot, product_snapshot, quantity, seq_len, seq_start, seq_end, create_time) "
            + "values (910001, '100001', 900001, ?, 900001, 900001, ?, ?, 1, 4, 1, 1, now())",
            ACTIVITY_ID, BARCODE1,
            "{\"brand\":\"快照品牌\",\"productCode\":\"SNAP001\",\"productName\":\"快照品名\","
                + "\"colorName\":\"快照颜色\",\"sizeName\":\"快照尺码\",\"barcode\":\"" + BARCODE1
                + "\",\"retailPrice\":299.00}");
        jdbcTemplate.update("update qrcode_unique_code set batch_item_id = 910001 where unique_value = ?",
            uniqueValue);

        String landing = htmlGet("/fawrs/qrcode/r?c=" + uniqueValue + "&s=" + signOf(uniqueValue));

        assertTrue(landing.contains("品牌：快照品牌"), landing);
        assertTrue(landing.contains("货号：SNAP001"), landing);
        assertTrue(landing.contains("品名：快照品名"), landing);
        assertTrue(landing.contains("颜色：快照颜色"), landing);
        assertTrue(landing.contains("尺码：快照尺码"), landing);
        assertTrue(landing.contains("吊牌价：299.00 元"), landing);
    }

    @Test
    @DisplayName("商品文本中的 HTML 在顾客页只按转义文本展示")
    void productTextIsEscaped() throws Exception {
        seedActivity();
        String uniqueValue = BARCODE1 + "0001";
        seedCode(uniqueValue, QrcodeUniqueCode.STATUS_UNREPORTED);
        jdbcTemplate.update("update product set name = ? where id = 900001",
            "<script>alert('xss')</script>");

        String landing = htmlGet("/fawrs/qrcode/r?c=" + uniqueValue
            + "&s=" + signOf(uniqueValue));

        assertFalse(landing.contains("<script>alert('xss')</script>"), landing);
        assertTrue(landing.contains("&lt;script&gt;alert(&#39;xss&#39;)&lt;/script&gt;"), landing);
    }

    @Test
    @DisplayName("领取校验：未加企微拒绝；同一 uid 可分别领取多枚码")
    void claimRejects() throws Exception {
        seedActivity();
        seedCode(BARCODE1 + "0001", QrcodeUniqueCode.STATUS_UNREPORTED);
        seedCode(BARCODE1 + "0002", QrcodeUniqueCode.STATUS_UNREPORTED);
        reportCode(BARCODE1 + "0001");
        reportCode(BARCODE1 + "0002");
        String s1 = signOf(BARCODE1 + "0001");
        String s2 = signOf(BARCODE1 + "0002");

        // 未绑定企微的 uid：领奖页与领取都拒
        String ghost = htmlGet("/fawrs/qrcode/claim?c=" + BARCODE1 + "0001&s=" + s1 + "&uid=wmockghost1");
        assertTrue(ghost.contains("请先添加企业微信"), ghost);
        String ghostDo = htmlPost("/fawrs/qrcode/claim/do", BARCODE1 + "0001", s1, "wmockghost1");
        assertTrue(ghostDo.contains("请先添加企业微信"), ghostDo);

        // 绑定并领取第一码
        bind(BARCODE1 + "0001", "wmockuser01");
        String ok = htmlPost("/fawrs/qrcode/claim/do", BARCODE1 + "0001", s1, "wmockuser01");
        assertTrue(ok.contains("领取成功"), ok);

        // 取消每用户限领后，同 uid 可领取第二枚码，但每枚码仍只能领取一次
        bind(BARCODE1 + "0002", "wmockuser01");
        String second = htmlPost("/fawrs/qrcode/claim/do", BARCODE1 + "0002", s2, "wmockuser01");
        assertTrue(second.contains("领取成功"), second);
        assertEquals(QrcodeUniqueCode.STATUS_CLAIMED, codeOf(BARCODE1 + "0002").getStatus(), "第二枚码正常翻已领奖");
        assertEquals(2, claimLogs().stream()
            .filter(log -> QrcodeClaimLog.STATUS_SUCCESS.equals(log.getStatus())).count(),
            "两枚码各有一条成功领取记录；未加微尝试仅保留失败留痕");
    }

    @Test
    @DisplayName("活动窗外与预算：已结束文案；预算仅够一单，第二单「已发完」")
    void windowAndBudget() throws Exception {
        // 窗外活动
        seedActivity(LocalDateTime.now().minusDays(10), LocalDateTime.now().minusDays(1), 0L);
        seedCode(BARCODE1 + "0001", QrcodeUniqueCode.STATUS_UNREPORTED);
        reportCode(BARCODE1 + "0001");
        String s1 = signOf(BARCODE1 + "0001");
        bind(BARCODE1 + "0001", "wmockuser01");

        String landing = htmlGet("/fawrs/qrcode/r?c=" + BARCODE1 + "0001&s=" + s1);
        assertTrue(landing.contains("活动已结束"), landing);
        String doClaim = htmlPost("/fawrs/qrcode/claim/do", BARCODE1 + "0001", s1, "wmockuser01");
        assertTrue(doClaim.contains("活动已结束"), doClaim);
        assertEquals(QrcodeUniqueCode.STATUS_REPORTED, codeOf(BARCODE1 + "0001").getStatus(), "窗外不翻码");
    }

    @Test
    @DisplayName("预算原子扣减：预算 100 分仅够一单，第二单拒发且已用额不回滚")
    void budgetExhausted() throws Exception {
        seedActivity(LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(30), 100L);
        seedCode(BARCODE1 + "0001", QrcodeUniqueCode.STATUS_UNREPORTED);
        seedCode(BARCODE1 + "0002", QrcodeUniqueCode.STATUS_UNREPORTED);
        reportCode(BARCODE1 + "0001");
        reportCode(BARCODE1 + "0002");
        bind(BARCODE1 + "0001", "wmockuser01");
        bind(BARCODE1 + "0002", "wmockuser02");

        String first = htmlPost("/fawrs/qrcode/claim/do", BARCODE1 + "0001", signOf(BARCODE1 + "0001"), "wmockuser01");
        assertTrue(first.contains("领取成功"), first);
        String second = htmlPost("/fawrs/qrcode/claim/do", BARCODE1 + "0002", signOf(BARCODE1 + "0002"), "wmockuser02");
        assertTrue(second.contains("已发完"), second);
        assertEquals(QrcodeUniqueCode.STATUS_REPORTED, codeOf(BARCODE1 + "0002").getStatus(), "预算不足不翻码");
        TenantHelper.dynamic(TENANT_A, () -> assertEquals(100L,
            activityMapper.selectById(ACTIVITY_ID).getBudgetUsedFen().longValue(), "已用额=首发 100 分"));
    }
}
