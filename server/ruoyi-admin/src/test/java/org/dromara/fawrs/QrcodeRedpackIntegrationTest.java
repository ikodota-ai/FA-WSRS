package org.dromara.fawrs;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimLog;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.gateway.RedpackService;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeClaimLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper;
import org.dromara.fawrs.qrcode.mapper.TenantWeworkConfigMapper;
import org.dromara.fawrs.qrcode.service.QrcodeSignService;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 红包发放与防重集成测试（M11-11.6，PRD §18.7/§18.9）
 * 矩阵：租户级凭证配置（AES 不落明文/脱敏视图/四要素校验/传空保持）→ 发放路由（无配置 Mock/wework 未齐全降级）→
 * 并发领取仅一单成功（原子翻码+claim_log 成功唯一约束双兜底）
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-qrreport-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-qrreport-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class QrcodeRedpackIntegrationTest {

    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String CLIENT_ID = "fawrsapp";
    private static final String TENANT_A = "100001";
    private static final String BARCODE1 = "690000000001";
    private static final long ACTIVITY_ID = 900001L;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private TenantWeworkConfigService configService;
    @Autowired
    private TenantWeworkConfigMapper configMapper;
    @Autowired
    private RedpackService redpackService;
    @Autowired
    private QrcodeUniqueCodeMapper uniqueCodeMapper;
    @Autowired
    private QrcodeActivityMapper activityMapper;
    @Autowired
    private QrcodeClaimLogMapper claimLogMapper;
    @Autowired
    private QrcodeWeworkBindMapper weworkBindMapper;
    @Autowired
    private QrcodeSignService signService;

    // ---------- 工具 ----------

    private String loginAdmin() throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                .header("clientid", ADMIN_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"tenantId\":\"" + TENANT_A + "\",\"username\":\"csa\",\"password\":\"123456\","
                    + "\"clientId\":\"" + ADMIN_CLIENT_ID + "\",\"grantType\":\"password\"}").getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = readJson(result);
        assertEquals(200, root.get("code").asInt(), "登录失败：" + root);
        return root.at("/data/access_token").asText();
    }

    private String loginStore() throws Exception {
        MvcResult result = mockMvc.perform(post("/store-api/auth/login")
                .header("clientid", CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identity\":\"store\",\"code\":\"S001\",\"password\":\"123456\"}".getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        return readJson(result).at("/data/access_token").asText();
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private void seedActivity(long budgetLimitFen) {
        TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeActivity activity = new QrcodeActivity();
            activity.setId(ACTIVITY_ID);
            activity.setTenantId(TENANT_A);
            activity.setName("并发测试活动");
            activity.setStatus(QrcodeActivity.STATUS_ENABLED);
            activity.setClaimStartTime(LocalDateTime.now().minusDays(1));
            activity.setClaimEndTime(LocalDateTime.now().plusDays(30));
            activity.setRewardRule("{\"type\":\"fixed\",\"amountFen\":100}");
            activity.setPerUserLimit(1);
            activity.setBudgetLimitFen(budgetLimitFen);
            activity.setBudgetUsedFen(0L);
            activity.setDelFlag("0");
            activity.setCreateTime(LocalDateTime.now());
            activityMapper.insert(activity);
        });
    }

    private void seedCode(String uniqueValue) {
        TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeUniqueCode code = new QrcodeUniqueCode();
            code.setTenantId(TENANT_A);
            code.setUniqueValue(uniqueValue);
            code.setBarcode(BARCODE1);
            code.setSeqNum(1L);
            code.setSeqLen(4);
            code.setActivityId(ACTIVITY_ID);
            code.setBatchId(900001L);
            code.setStatus(QrcodeUniqueCode.STATUS_UNREPORTED);
            code.setCreateTime(LocalDateTime.now());
            uniqueCodeMapper.insert(code);
        });
    }

    private void reportCode(String uniqueValue) throws Exception {
        String token = loginStore();
        MvcResult result = mockMvc.perform(post("/store-api/sale/submit")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"requestId\":\"rp-req-" + uniqueValue + "\",\"items\":[{\"barcode\":\"" + BARCODE1
                    + "\",\"qty\":1,\"uniqueValues\":[\"" + uniqueValue + "\"]}]}").getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        assertEquals(200, readJson(result).get("code").asInt());
    }

    private void bind(String uniqueValue, String uid) {
        TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeWeworkBind bind = new QrcodeWeworkBind();
            bind.setTenantId(TENANT_A);
            bind.setCodeId(uniqueCodeMapper.selectOne(new LambdaQueryWrapper<QrcodeUniqueCode>()
                .eq(QrcodeUniqueCode::getUniqueValue, uniqueValue)).getId());
            bind.setUniqueValue(uniqueValue);
            bind.setExternalUserid(uid);
            bind.setCreateTime(LocalDateTime.now());
            weworkBindMapper.insert(bind);
        });
    }

    private String signOf(String uniqueValue) {
        return TenantHelper.dynamic(TENANT_A, () -> signService.sign(TENANT_A, uniqueValue, ACTIVITY_ID));
    }

    // ---------- 用例 ----------

    @Test
    @DisplayName("凭证配置：AES 不落明文/脱敏视图/传空保持/四要素校验/路由降级")
    void configSaveAndRouting() throws Exception {
        String token = loginAdmin();

        // wework 四要素不全 → 400
        MvcResult bad = mockMvc.perform(put("/fawrs/wework-config")
                .header("clientid", ADMIN_CLIENT_ID).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"provider\":\"wework\",\"corpId\":\"ww123\"}".getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        assertNotNull(readJson(bad));
        org.junit.jupiter.api.Assertions.assertNotEquals(200, readJson(bad).get("code").asInt(), "四要素不全应拒绝");

        // 完整保存 wework
        MvcResult saved = mockMvc.perform(put("/fawrs/wework-config")
                .header("clientid", ADMIN_CLIENT_ID).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"provider\":\"wework\",\"corpId\":\"ww123456\",\"corpSecret\":\"secret-abc\","
                    + "\"mchId\":\"1600000001\",\"apiV3Key\":\"v3key-xyz\",\"contactConfigId\":\"cfg-1\","
                    + "\"contactQrUrl\":\"http://img/contact.png\"}").getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        assertEquals(200, readJson(saved).get("code").asInt(), "保存失败：" + readJson(saved));

        // AES 不落明文 + ready
        TenantHelper.dynamic(TENANT_A, () -> {
            TenantWeworkConfig row = configMapper.selectOne(new LambdaQueryWrapper<TenantWeworkConfig>()
                .eq(TenantWeworkConfig::getTenantId, TENANT_A));
            assertNotNull(row);
            assertFalse(row.getCorpSecretEnc().contains("secret-abc"), "密文不含明文");
            assertFalse(row.getApiV3KeyEnc().contains("v3key-xyz"), "密文不含明文");
            assertTrue(configService.ready(row));
            assertEquals("secret-abc", configService.corpSecretOf(row), "可解密");
        });

        // 脱敏视图：密钥只回 has 布尔
        MvcResult view = mockMvc.perform(get("/fawrs/wework-config")
                .header("clientid", ADMIN_CLIENT_ID).header("Authorization", "Bearer " + token))
            .andExpect(status().isOk()).andReturn();
        JsonNode data = readJson(view).at("/data");
        assertEquals("wework", data.get("provider").asText());
        assertTrue(data.get("hasCorpSecret").asBoolean());
        assertTrue(data.get("ready").asBoolean());
        assertTrue(data.get("corpSecret") == null || data.get("corpSecret").isNull(), "密钥不回传");

        // secret 传空保持不变
        mockMvc.perform(put("/fawrs/wework-config")
                .header("clientid", ADMIN_CLIENT_ID).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"provider\":\"wework\",\"corpId\":\"ww123456\",\"mchId\":\"1600000001\"}")
                    .getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk());
        TenantHelper.dynamic(TENANT_A, () -> assertEquals("secret-abc",
            configService.corpSecretOf(configMapper.selectOne(new LambdaQueryWrapper<TenantWeworkConfig>()
                .eq(TenantWeworkConfig::getTenantId, TENANT_A))), "传空保持原密钥"));

        ServiceException error = assertThrows(ServiceException.class,
            () -> redpackService.send(TENANT_A, "wmockabcdef", 100, "测试活动"));
        assertTrue(error.getMessage().contains("企微红包配置不完整"), "wework 缺支付材料必须直接拒绝");
    }

    @Test
    @DisplayName("并发防重：两线程同码同 uid 领取，仅一单成功（原子翻码+成功唯一约束双兜底）")
    void concurrentClaimOnlyOneSuccess() throws Exception {
        seedActivity(100000L);
        seedCode(BARCODE1 + "0001");
        reportCode(BARCODE1 + "0001");
        bind(BARCODE1 + "0001", "wmockuser01");
        String sign = signOf(BARCODE1 + "0001");

        AtomicInteger successPages = new AtomicInteger();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch fire = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(2);
        Runnable task = () -> {
            try {
                ready.countDown();
                fire.await(5, TimeUnit.SECONDS);
                MvcResult result = mockMvc.perform(post("/fawrs/qrcode/claim/do")
                        .header("clientid", CLIENT_ID)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("c", BARCODE1 + "0001").param("s", sign).param("uid", "wmockuser01"))
                    .andExpect(status().isOk()).andReturn();
                String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
                if (html.contains("领取成功")) {
                    successPages.incrementAndGet();
                }
            } catch (Exception ignored) {
                // 并发败方走「已被领取/系统繁忙」页，均属正常拦截
            } finally {
                doneLatch.countDown();
            }
        };
        Thread t1 = new Thread(task);
        Thread t2 = new Thread(task);
        t1.start();
        t2.start();
        assertTrue(ready.await(5, TimeUnit.SECONDS));
        fire.countDown();
        assertTrue(doneLatch.await(60, TimeUnit.SECONDS));

        TenantHelper.dynamic(TENANT_A, () -> {
            List<QrcodeClaimLog> logs = claimLogMapper.selectList(new LambdaQueryWrapper<QrcodeClaimLog>()
                .eq(QrcodeClaimLog::getUniqueValue, BARCODE1 + "0001"));
            long successCount = logs.stream().filter(l -> QrcodeClaimLog.STATUS_SUCCESS.equals(l.getStatus())).count();
            assertEquals(1, successCount, "成功领取仅一单：" + logs.size() + " 条留痕");
            QrcodeUniqueCode code = uniqueCodeMapper.selectOne(new LambdaQueryWrapper<QrcodeUniqueCode>()
                .eq(QrcodeUniqueCode::getUniqueValue, BARCODE1 + "0001"));
            assertEquals(QrcodeUniqueCode.STATUS_CLAIMED, code.getStatus());
            assertEquals(100, code.getClaimAmount().intValue(), "金额只计一份");
            assertEquals(100L, activityMapper.selectById(ACTIVITY_ID).getBudgetUsedFen().longValue(),
                "预算只扣一份");
        });
        assertTrue(successPages.get() <= 1, "成功页至多一个");
    }
}
