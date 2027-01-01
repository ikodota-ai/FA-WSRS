package org.dromara.fawrs;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.platform.expiry.TenantExpiryService;
import org.dromara.system.domain.SysTenant;
import org.dromara.system.mapper.SysTenantMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * M14.1 租户到期管理：到期前提醒横幅 / 到期自动停用巡检 / 运营看板新指标
 * （到期登录拦截框架自带 tenant.expired，本类覆盖提醒与巡检闭环）
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class TenantExpiryIntegrationTest {

    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private SysTenantMapper sysTenantMapper;
    @Autowired
    private TenantExpiryService tenantExpiryService;
    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;
    @Autowired
    private org.springframework.cache.CacheManager cacheManager;

    /**
     * 缓存卫生（血泪坑）：sale-seed/clean 原生 SQL 改 sys_tenant 不过框架缓存，
     * 本类把 100002 停用过，queryByTenantId 会把 status='1' 缓存进 Redis（sys_tenant#30d 跨运行存活），
     * 后续测试类 csb 登录会读到「租户已禁用」——逐方法后清缓存字段。
     */
    @org.junit.jupiter.api.AfterEach
    void evictTenantCache() {
        org.springframework.cache.Cache cache = cacheManager.getCache(org.dromara.common.core.constant.CacheNames.SYS_TENANT);
        if (cache != null) {
            cache.evict("100001");
            cache.evict("100002");
        }
    }

    private HttpHeaders auth(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("Authorization", "Bearer " + token);
        headers.add("clientid", ADMIN_CLIENT_ID);
        return headers;
    }

    private String login(String tenantId, String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                .header("clientid", ADMIN_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"tenantId\":\"" + tenantId + "\",\"username\":\"" + username + "\",\"password\":\"" + password + "\","
                    + "\"clientId\":\"" + ADMIN_CLIENT_ID + "\",\"grantType\":\"password\"}"))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, root.at("/code").asInt(), "登录失败：" + root);
        return root.at("/data/access_token").asText();
    }

    private JsonNode call(String token, String url) throws Exception {
        MvcResult result = mockMvc.perform(get(url).headers(auth(token)))
            .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private void setExpire(String tenantId, long plusDays) {
        TenantHelper.ignore(() -> {
            SysTenant update = new SysTenant();
            update.setExpireTime(Date.from(LocalDateTime.now().plusDays(plusDays).atZone(ZoneId.systemDefault()).toInstant()));
            sysTenantMapper.update(update, new LambdaQueryWrapper<SysTenant>().eq(SysTenant::getTenantId, tenantId));
        });
    }

    private String tenantStatus(String tenantId) {
        return TenantHelper.ignore(() -> {
            SysTenant row = sysTenantMapper.selectOne(new LambdaQueryWrapper<SysTenant>()
                .eq(SysTenant::getTenantId, tenantId).last("limit 1"));
            return row == null ? null : row.getStatus();
        });
    }

    @Test
    @DisplayName("到期提醒：5 天后到期→横幅提醒；30 天后→不提醒；无到期时间→不提醒")
    void expiryNotice() throws Exception {
        setExpire("100001", 5);
        String csa = login("100001", "csa", "123456");
        JsonNode notice = call(csa, "/fawrs/workbench/notice");
        assertTrue(notice.at("/data/remind").asBoolean(), "5 天内应提醒：" + notice);
        assertEquals(5, notice.at("/data/daysLeft").asInt(), "剩余天数");
        assertTrue(notice.at("/data/message").asText().contains("到期"), "提醒文案");

        setExpire("100001", 30);
        JsonNode far = call(csa, "/fawrs/workbench/notice");
        assertTrue(!far.at("/data/remind").asBoolean(), "30 天不提醒：" + far);
        assertEquals(30, far.at("/data/daysLeft").asInt(), "剩余天数仍返回");

        // 平台租户不提醒
        String admin = login("000000", "admin", "admin123");
        // 平台超管无 workbench 权限时 403 属预期，此处直接校验服务层
        assertTrue(!tenantExpiryService.notice("000000").get("remind").equals(Boolean.TRUE), "平台租户不提醒");
    }

    @Test
    @DisplayName("到期巡检：超过 7 天宽限才自动停用并标记 EXPIRED")
    void autoDisableExpired() throws Exception {
        setExpire("100002", -8);
        assertEquals("0", tenantStatus("100002"), "巡检前正常");

        tenantExpiryService.scheduledDisableExpired();
        assertEquals("1", tenantStatus("100002"), "超过宽限期应自动停用");
        assertEquals("EXPIRED", jdbcTemplate.queryForObject(
            "select disabled_reason from tenant_billing_config where tenant_id='100002'", String.class),
            "应记录自动停用原因");

        MvcResult result = mockMvc.perform(post("/auth/login")
                .header("clientid", ADMIN_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"tenantId\":\"100002\",\"username\":\"csb\",\"password\":\"123456\","
                    + "\"clientId\":\"" + ADMIN_CLIENT_ID + "\",\"grantType\":\"password\"}"))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertNotEquals(200, root.at("/code").asInt(), "停用租户登录应被拒：" + root);
    }

    @Test
    @DisplayName("到期巡检：宽限期内不自动停用")
    void gracePeriodKeepsTenantActive() {
        setExpire("100002", -1);

        tenantExpiryService.scheduledDisableExpired();

        assertEquals("0", tenantStatus("100002"), "昨天到期仍在 7 天宽限期内，不应停用");
    }

    @Test
    @DisplayName("运营看板新指标：扫码量/活跃企业/红包金额/即将到期列表")
    void opsStatsNewMetrics() throws Exception {
        setExpire("100001", 10);
        String admin = login("000000", "admin", "admin123");
        JsonNode ops = call(admin, "/fawrs/platform/ops/stats");
        JsonNode data = ops.at("/data");
        assertTrue(data.has("todayScans") && data.has("totalScans"), "扫码量指标：" + data);
        assertTrue(data.has("activeTenants7d"), "活跃企业指标");
        assertTrue(data.has("totalClaims") && data.has("totalClaimedYuan"), "红包指标");
        assertTrue(data.at("/totalScans").asLong() >= data.at("/todayScans").asLong(), "累计>=今日");

        JsonNode expiring = data.at("/expiringTenants");
        assertTrue(expiring.isArray(), "即将到期为数组");
        boolean hit = false;
        for (JsonNode row : expiring) {
            if ("100001".equals(row.at("/tenantId").asText())) {
                hit = true;
                assertEquals(10, row.at("/daysLeft").asInt(), "10 天后到期");
                assertTrue(!row.at("/expired").asBoolean(), "未过期");
            }
        }
        assertTrue(hit, "即将到期应含 100001：" + expiring);
    }
}
