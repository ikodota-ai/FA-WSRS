package org.dromara.fawrs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.common.redis.utils.RedisUtils;
import org.dromara.fawrs.demo.DemoModeService;
import org.dromara.fawrs.demo.DemoResetService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * M13 演示模式集成测试
 * readonly：演示租户写请求 403（admin/门店端双端），非演示租户与 GET 不受影响，off 恢复；
 * reset：造脏数据 → DemoResetService.reset → 商家/销售单/码状态回基线；info 横幅按模式出文案
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class DemoModeIntegrationTest {

    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String APP_CLIENT_ID = "fawrsapp";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private DemoResetService demoResetService;
    @Autowired
    private DemoModeService demoModeService;

    private String originalDemoTenants;

    /**
     * V21 平台演示账号（900021）范围/额度行自愈：曾被其他测试类清理脚本全表清波及，
     * 逐方法前补齐，保证 platformDemoAccount 不依赖跨类执行顺序。
     */
    @BeforeEach
    void ensurePdemoRows() {
        originalDemoTenants = jdbcTemplate.queryForObject(
            "select config_value from sys_config where tenant_id='000000' and config_key=?",
            String.class, DemoModeService.KEY_TENANTS);
        jdbcTemplate.update("delete from user_tenant_scope where user_id = 900021");
        jdbcTemplate.update("insert into user_tenant_scope (tenant_id, user_id, scoped_tenant_id, create_by, create_time) values ('000000', 900021, '100001', 1, now())");
        jdbcTemplate.update("insert into user_tenant_scope (tenant_id, user_id, scoped_tenant_id, create_by, create_time) values ('000000', 900021, '100002', 1, now())");
        setDemoTenants("100001,100002");
        Integer extCnt = jdbcTemplate.queryForObject(
            "select count(*) from platform_user_ext where user_id = 900021", Integer.class);
        if (extCnt == null || extCnt == 0) {
            jdbcTemplate.update("insert into platform_user_ext (user_id, tenant_id, tenant_quota, create_by, create_time) values (900021, '000000', 0, 1, now())");
        }
    }

    @AfterEach
    void restoreMode() {
        setDemoMode(DemoModeService.MODE_OFF);
        if (originalDemoTenants != null) {
            setDemoTenants(originalDemoTenants);
        }
        cleanupDemoSeedRows();
    }

    /**
     * demo 种子在测试库插入的 qrcode 域行不属于 sale-clean 清理范围，逐方法后清掉，
     * 避免污染后续测试类（QrcodeRedpack 自建活动 900001 主键冲突 / QrcodeSchema 行数偏多）。
     * 注意：sys_user/sys_role/sys_dept 不能清——测试库 csa/csb 是持久行，sale-seed 不重建。
     */
    private void cleanupDemoSeedRows() {
        String[] tables = {"qrcode_claim_log", "qrcode_scan_log", "qrcode_wework_bind",
            "qrcode_unique_code", "qrcode_batch", "qrcode_activity", "qrcode_secret"};
        for (String table : tables) {
            jdbcTemplate.execute("delete from " + table + " where tenant_id in ('100001','100002')");
        }
    }

    @Test
    @DisplayName("readonly：演示租户 admin/门店端写 403，GET 与非演示租户不受影响，off 恢复")
    void readonlyMode() throws Exception {
        setDemoMode(DemoModeService.MODE_READONLY);
        assertEquals(DemoModeService.MODE_READONLY, demoModeService.mode(), "模式应切到 readonly");
        assertTrue(demoModeService.isReadonlyActive("100001"), "100001 应判定只读生效");
        String csaToken = login("100001", "csa", "123456");
        String adminToken = login("000000", "admin", "admin123");

        // GET 放行
        JsonNode list = call(csaToken, ADMIN_CLIENT_ID, "GET", "/fawrs/org/merchant/list?pageNum=1&pageSize=10", null);
        assertEquals(200, list.get("code").asInt(), "只读模式 GET 应放行：" + list);

        // 演示租户写 403
        JsonNode blocked = call(csaToken, ADMIN_CLIENT_ID, "POST", "/fawrs/org/merchant",
            "{\"code\":\"MRO1\",\"name\":\"只读拦截商家\",\"password\":\"123456\"}");
        assertEquals(403, blocked.get("code").asInt(), "只读模式写应 403：" + blocked);
        assertTrue(blocked.get("msg").asText().contains("只读模式"), blocked.toString());

        // 门店端写 403
        String storeToken = storeLogin();
        JsonNode storeBlocked = call(storeToken, APP_CLIENT_ID, "POST", "/store-api/sale/submit",
            "{\"requestId\":\"demo-ro-1\",\"items\":[{\"barcode\":\"690000000001\",\"qty\":1}]}");
        assertEquals(403, storeBlocked.get("code").asInt(), "门店端写应 403：" + storeBlocked);

        // 非演示租户（平台 admin）写不受影响
        JsonNode adminWrite = call(adminToken, ADMIN_CLIENT_ID, "GET", "/fawrs/demo/info", null);
        assertEquals(200, adminWrite.get("code").asInt());
        assertEquals(false, adminWrite.at("/data/active").asBoolean(), "平台租户不受演示模式影响");

        // info 横幅：演示租户只读文案
        JsonNode info = call(csaToken, ADMIN_CLIENT_ID, "GET", "/fawrs/demo/info", null);
        assertEquals(true, info.at("/data/active").asBoolean());
        assertEquals("readonly", info.at("/data/mode").asText());
        assertTrue(info.at("/data/message").asText().contains("只读"), info.toString());

        // off 恢复可写
        setDemoMode(DemoModeService.MODE_OFF);
        JsonNode infoOff = call(csaToken, ADMIN_CLIENT_ID, "GET", "/fawrs/demo/info", null);
        assertEquals(false, infoOff.at("/data/active").asBoolean(), "off 应关闭演示标记");
    }

    @Test
    @DisplayName("reset：造脏数据 → 手动重置 → 商家/销售单/码/预算回基线")
    void resetMode() throws Exception {
        setDemoMode(DemoModeService.MODE_RESET);
        String csaToken = login("100001", "csa", "123456");

        // 造脏：新建商家 + 门店报一单
        JsonNode created = call(csaToken, ADMIN_CLIENT_ID, "POST", "/fawrs/org/merchant",
            "{\"code\":\"MRS01\",\"username\":\"owner\",\"name\":\"重置验证商家\",\"password\":\"123456\"}");
        assertEquals(200, created.get("code").asInt(), "reset 模式应可写：" + created);
        String storeToken = storeLogin();
        JsonNode submit = call(storeToken, APP_CLIENT_ID, "POST", "/store-api/sale/submit",
            "{\"requestId\":\"demo-reset-1\",\"items\":[{\"barcode\":\"690000000001\",\"qty\":1}]}");
        assertEquals(200, submit.get("code").asInt(), "上报失败：" + submit);
        Integer dirtyMerchants = jdbcTemplate.queryForObject(
            "select count(*) from merchant where tenant_id='100001'", Integer.class);
        assertEquals(2, dirtyMerchants, "脏商家已建");
        Integer dirtySales = jdbcTemplate.queryForObject(
            "select count(*) from sale_order where tenant_id='100001'", Integer.class);
        assertTrue(dirtySales >= 1, "脏销售单已报");

        // 手动重置 → 回基线
        assertEquals(1, demoResetService.reset("集成测试"), "重置应成功");
        Integer merchants = jdbcTemplate.queryForObject(
            "select count(*) from merchant where tenant_id='100001'", Integer.class);
        assertEquals(1, merchants, "商家回基线（仅种子 1 家）");
        Integer sales = jdbcTemplate.queryForObject(
            "select count(*) from sale_order where tenant_id='100001'", Integer.class);
        assertEquals(0, sales, "销售单清空");
        String codeStatus = jdbcTemplate.queryForObject(
            "select status from qrcode_unique_code where unique_value='6900000000010002'", String.class);
        assertEquals("0", codeStatus, "码回未上报");
        Long budgetUsed = jdbcTemplate.queryForObject(
            "select budget_used_fen from qrcode_activity where id=900001", Long.class);
        assertEquals(0L, budgetUsed, "预算占用清零");
        Integer balance = jdbcTemplate.queryForObject(
            "select balance from tenant_account where tenant_id='100001'", Integer.class);
        assertEquals(100000, balance, "计费余额回基线");
        Integer currentPermissions = jdbcTemplate.queryForObject(
            "select count(*) from sys_role_menu where role_id in (900001,900002) "
                + "and menu_id in (1013,901301,901302,901303,901304)", Integer.class);
        assertEquals(10, currentPermissions, "重置后两个企业管理员必须保留菜单查询、发码、导出、身份查看和归属改派权限");

        // 平台手动重置端点（000000 触发）
        String adminToken = login("000000", "admin", "admin123");
        JsonNode manual = call(adminToken, ADMIN_CLIENT_ID, "POST", "/fawrs/platform/demo/reset", null);
        assertEquals(200, manual.get("code").asInt(), manual.toString());
        assertEquals(true, manual.at("/data/reset").asBoolean(), "平台手动重置应成功：" + manual);
    }

    @Test
    @DisplayName("平台 demo 只读账号：仅见企业A/B、写 403、独立于演示模式（off 下仍只读）")
    void platformDemoAccount() throws Exception {
        // 模式 off——账号级只读不受模式影响
        setDemoMode(DemoModeService.MODE_OFF);
        String demoToken = login("000000", "demo", "123456");

        // 横幅：只读账号文案
        JsonNode info = call(demoToken, ADMIN_CLIENT_ID, "GET", "/fawrs/demo/info", null);
        assertEquals(true, info.at("/data/active").asBoolean(), info.toString());
        assertEquals("account", info.at("/data/mode").asText());
        assertTrue(info.at("/data/message").asText().contains("只读"), info.toString());

        // 企业范围：tenant/list 仅见企业A/B（scope 过滤）
        JsonNode tenants = call(demoToken, ADMIN_CLIENT_ID, "GET", "/fawrs/platform/tenant/list", null);
        assertEquals(200, tenants.get("code").asInt(), "企业列表 GET 应放行：" + tenants);
        assertEquals(2, tenants.at("/data").size(), "demo 仅见企业A/B：" + tenants);
        for (JsonNode row : tenants.at("/data")) {
            String tid = row.get("tenantId").asText();
            assertTrue("100001".equals(tid) || "100002".equals(tid), "越界企业：" + row);
        }

        // 越界访问企业外资源 → 403
        JsonNode outOfScope = call(demoToken, ADMIN_CLIENT_ID, "GET",
            "/fawrs/platform/wechatopen/authorizer/100003", null);
        assertEquals(403, outOfScope.get("code").asInt(), "越界企业应 403：" + outOfScope);

        // 写一律 403（off 模式下仍拦）
        JsonNode blocked = call(demoToken, ADMIN_CLIENT_ID, "POST", "/fawrs/platform/demo/reset", null);
        assertEquals(403, blocked.get("code").asInt(), "demo 账号写应 403：" + blocked);
        assertTrue(blocked.get("msg").asText().contains("演示账号为只读"), blocked.toString());

        // 超管 admin 不受只读账号清单影响
        String adminToken = login("000000", "admin", "admin123");
        JsonNode adminReset = call(adminToken, ADMIN_CLIENT_ID, "POST", "/fawrs/platform/demo/reset", null);
        assertEquals(200, adminReset.get("code").asInt(), "admin 写应放行：" + adminReset);
    }

    @Test
    @DisplayName("平台演示配置只读取 000000，其他租户同名配置不得串租或导致多行查询")
    void platformConfigIgnoresOtherTenantRows() {
        jdbcTemplate.update("delete from sys_config where config_id = 990424901");
        try {
            jdbcTemplate.update("update sys_config set config_key = 'fawrs.demo.mode.platform-backup' "
                + "where tenant_id = '000000' and config_key = ?", DemoModeService.KEY_MODE);
            jdbcTemplate.update("insert into sys_config "
                + "(config_id, tenant_id, config_name, config_key, config_value, config_type, create_by, create_time) "
                + "values (990424901, '990424', '串租测试', ?, ?, 'N', 1, now())",
                DemoModeService.KEY_MODE, DemoModeService.MODE_RESET);
            RedisUtils.deleteObject(DemoModeService.CACHE_KEY_PREFIX + DemoModeService.KEY_MODE);

            assertEquals(DemoModeService.MODE_OFF, demoModeService.mode(),
                "平台 000000 缺少配置时应回退 off，不能读取 990424 的 reset");
        } finally {
            jdbcTemplate.update("delete from sys_config where config_id = 990424901");
            jdbcTemplate.update("update sys_config set config_key = ? "
                + "where tenant_id = '000000' and config_key = 'fawrs.demo.mode.platform-backup'",
                DemoModeService.KEY_MODE);
            RedisUtils.deleteObject(DemoModeService.CACHE_KEY_PREFIX + DemoModeService.KEY_MODE);
        }
    }

    // ---------- 内部 ----------

    private void setDemoMode(String mode) {
        jdbcTemplate.update("update sys_config set config_value=? where config_key=?", mode, DemoModeService.KEY_MODE);
        RedisUtils.deleteObject(DemoModeService.CACHE_KEY_PREFIX + DemoModeService.KEY_MODE);
    }

    private void setDemoTenants(String tenants) {
        jdbcTemplate.update("update sys_config set config_value=? where tenant_id='000000' and config_key=?",
            tenants, DemoModeService.KEY_TENANTS);
        RedisUtils.deleteObject(DemoModeService.CACHE_KEY_PREFIX + DemoModeService.KEY_TENANTS);
    }

    private String login(String tenantId, String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                .header("clientid", ADMIN_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"tenantId\":\"" + tenantId + "\",\"username\":\"" + username + "\",\"password\":\""
                    + password + "\",\"clientId\":\"" + ADMIN_CLIENT_ID + "\",\"grantType\":\"password\"}")
                    .getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = readJson(result);
        assertEquals(200, root.get("code").asInt(), "登录失败(" + tenantId + "/" + username + ")：" + root);
        return root.at("/data/access_token").asText();
    }

    private String storeLogin() throws Exception {
        MvcResult result = mockMvc.perform(post("/store-api/auth/login")
                .header("clientid", APP_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identity\":\"store\",\"code\":\"S001\",\"password\":\"123456\"}".getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = readJson(result);
        assertEquals(200, root.get("code").asInt(), "门店登录失败：" + root);
        return root.at("/data/access_token").asText();
    }

    private JsonNode call(String token, String clientId, String method, String url, String body) throws Exception {
        var request = "POST".equals(method) ? post(url) : get(url);
        HttpHeaders headers = new HttpHeaders();
        headers.add("clientid", clientId);
        headers.add("Authorization", "Bearer " + token);
        request.headers(headers);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body.getBytes(StandardCharsets.UTF_8));
        }
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        return readJson(result);
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
