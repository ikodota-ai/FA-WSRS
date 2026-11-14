package org.dromara.fawrs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 平台子账号与代理商集成测试（M11-11.1b）
 * 种子：企业租户A(100001)/B(100002) + 平台受限角色 900201（菜单=平台运营目录/租户计费/支付订单/计费流水）
 * 矩阵：主管理员全量 / 代理商范围隔离 / 越权 403 / 空范围 / 开户配额与自动授权 / 主管理员保护 / 功能权限闸 / CRUD / 入参校验
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-platform-subuser-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-platform-subuser-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class PlatformSubUserIntegrationTest {

    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final long ROLE_AGENT = 900201L;
    private static final String TENANT_A = "100001";
    private static final String TENANT_B = "100002";
    private static final long ADMIN_USER = 1L;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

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

    private long createAgent(String token, String userName, String tenantIdsJson, int quota) throws Exception {
        JsonNode created = call(token, "POST", "/fawrs/platform/subuser",
            "{\"userName\":\"" + userName + "\",\"nickName\":\"测试\" ,\"password\":\"123456\","
                + "\"roleIds\":[" + ROLE_AGENT + "],\"tenantIds\":" + tenantIdsJson + ",\"quota\":" + quota + "}");
        assertEquals(200, created.get("code").asInt(), "创建子账号失败：" + created);
        return created.at("/data").asLong();
    }

    private String openTenant(String token, String companyName) throws Exception {
        JsonNode opened = call(token, "POST", "/fawrs/platform/tenant/open",
            "{\"companyName\":\"" + companyName + "\",\"contactUserName\":\"测试联系人\",\"contactPhone\":\"13900000000\","
                + "\"username\":\"itp" + System.nanoTime() % 100000000 + "\",\"password\":\"123456\"}");
        assertEquals(200, opened.get("code").asInt(), "开户失败：" + opened);
        return opened.at("/data/tenantId").asText();
    }

    private JsonNode tryOpenTenant(String token, String companyName) throws Exception {
        return call(token, "POST", "/fawrs/platform/tenant/open",
            "{\"companyName\":\"" + companyName + "\",\"contactUserName\":\"测试联系人\",\"contactPhone\":\"13900000000\","
                + "\"username\":\"itp" + System.nanoTime() % 100000000 + "\",\"password\":\"123456\"}");
    }

    private boolean listContains(JsonNode list, String tenantId) {
        for (JsonNode row : list.at("/data")) {
            if (tenantId.equals(row.at("/tenantId").asText())) {
                return true;
            }
        }
        return false;
    }

    // ---------- 测试矩阵 ----------

    @Test
    @DisplayName("主管理员全量：子账号页含全部企业标记；租户列表覆盖种子企业")
    void adminFullView() throws Exception {
        String admin = login("000000", "admin", "admin123");

        JsonNode page = call(admin, "GET", "/fawrs/platform/subuser/page?pageNum=1&pageSize=50", null);
        boolean foundAdmin = false;
        for (JsonNode row : page.at("/rows")) {
            if (row.at("/userId").asLong() == ADMIN_USER) {
                foundAdmin = true;
                assertTrue(row.at("/superAdmin").asBoolean(), "主管理员标记");
                assertEquals("全部企业", row.at("/scopeSummary").asText(), "主管理员范围摘要");
            }
        }
        assertTrue(foundAdmin, "子账号页含主管理员：" + page);

        JsonNode list = call(admin, "GET", "/fawrs/platform/tenant/list", null);
        assertTrue(listContains(list, TENANT_A) && listContains(list, TENANT_B), "主管理员可见全部种子企业：" + list);
    }

    @Test
    @DisplayName("代理商隔离：只见授权企业；越权改参 403；无菜单权限接口 403")
    void agentScopeIsolation() throws Exception {
        String admin = login("000000", "admin", "admin123");
        createAgent(admin, "itpagA", "[\"" + TENANT_A + "\"]", 2);
        String agent = login("000000", "itpagA", "123456");

        JsonNode list = call(agent, "GET", "/fawrs/platform/tenant/list", null);
        assertEquals(1, list.at("/data").size(), "只见授权企业：" + list);
        assertEquals(TENANT_A, list.at("/data/0/tenantId").asText());

        JsonNode denied = call(agent, "PUT", "/fawrs/platform/tenant/" + TENANT_B + "/billing-params",
            "{\"pricePerItem\":0.5}");
        assertEquals(403, denied.get("code").asInt(), "越权改参应 403：" + denied);

        assertEquals(403, call(agent, "GET", "/fawrs/platform/config", null).get("code").asInt(), "无配置菜单应 403");
        assertEquals(403, call(agent, "GET", "/fawrs/platform/ops/stats", null).get("code").asInt(), "无运营报表菜单应 403");
        assertEquals(403, call(agent, "GET", "/fawrs/platform/subuser/page", null).get("code").asInt(), "无子账号菜单应 403");

        JsonNode flows = call(agent, "GET", "/fawrs/platform/flow/page?pageNum=1&pageSize=10", null);
        assertEquals(200, flows.get("code").asInt(), "有流水菜单权限：" + flows);
    }

    @Test
    @DisplayName("空范围：看不到任何企业（空≠全部）")
    void emptyScope() throws Exception {
        String admin = login("000000", "admin", "admin123");
        createAgent(admin, "itpagB", "[]", 1);
        String agent = login("000000", "itpagB", "123456");

        JsonNode list = call(agent, "GET", "/fawrs/platform/tenant/list", null);
        assertEquals(0, list.at("/data").size(), "空范围应零企业：" + list);
    }

    @Test
    @DisplayName("开户配额：开户自动授权占 1 格；达上限拦截；提额后放行")
    void openTenantQuota() throws Exception {
        String admin = login("000000", "admin", "admin123");
        long userId = createAgent(admin, "itpagC", "[\"" + TENANT_A + "\"]", 2);
        String agent = login("000000", "itpagC", "123456");

        String first = openTenant(agent, "itp企业甲");
        JsonNode list = call(agent, "GET", "/fawrs/platform/tenant/list", null);
        assertEquals(2, list.at("/data").size(), "开户后自动授权：" + list);
        assertTrue(listContains(list, first), "新企业出现在代理商列表");

        JsonNode blocked = tryOpenTenant(agent, "itp企业乙");
        assertNotEquals(200, blocked.get("code").asInt(), "第 3 户应被配额拦截");
        assertTrue(blocked.get("msg").asText().contains("配额上限"), "配额提示：" + blocked);

        JsonNode raised = call(admin, "PUT", "/fawrs/platform/subuser/" + userId, "{\"quota\":3}");
        assertEquals(200, raised.get("code").asInt(), "提额失败：" + raised);
        String third = openTenant(agent, "itp企业乙");
        JsonNode list2 = call(agent, "GET", "/fawrs/platform/tenant/list", null);
        assertTrue(listContains(list2, third), "提额后开户成功");
        assertEquals(3, list2.at("/data").size(), "名下 3 户");

        JsonNode detail = call(admin, "GET", "/fawrs/platform/subuser/" + userId, null);
        assertEquals(3, detail.at("/data/tenantIds").size(), "详情回显 3 个授权企业");
        assertEquals(3, detail.at("/data/quota").asInt(), "详情回显配额");
    }

    @Test
    @DisplayName("主管理员保护：角色/状态/删除均被拒；自删被拒")
    void superadminProtection() throws Exception {
        String admin = login("000000", "admin", "admin123");

        JsonNode editRoles = call(admin, "PUT", "/fawrs/platform/subuser/" + ADMIN_USER,
            "{\"nickName\":\"平台主管理员\",\"roleIds\":[" + ROLE_AGENT + "]}");
        assertNotEquals(200, editRoles.get("code").asInt(), "主管理员角色不可改：" + editRoles);

        JsonNode status = call(admin, "PUT", "/fawrs/platform/subuser/" + ADMIN_USER + "/status/1", null);
        assertNotEquals(200, status.get("code").asInt(), "主管理员不可停用：" + status);

        JsonNode deleted = call(admin, "DELETE", "/fawrs/platform/subuser/" + ADMIN_USER, null);
        assertNotEquals(200, deleted.get("code").asInt(), "主管理员不可删除（自删同拒）：" + deleted);
    }

    @Test
    @DisplayName("CRUD 闭环：创建→回显→改范围→重置密码→删除后不可登录")
    void crudRoundTrip() throws Exception {
        String admin = login("000000", "admin", "admin123");
        long userId = createAgent(admin, "itpagD", "[\"" + TENANT_A + "\"]", 5);

        JsonNode detail = call(admin, "GET", "/fawrs/platform/subuser/" + userId, null);
        assertEquals("itpagD", detail.at("/data/userName").asText());
        assertEquals(ROLE_AGENT, detail.at("/data/roleIds/0").asLong());
        assertEquals(TENANT_A, detail.at("/data/tenantIds/0").asText());
        assertEquals(5, detail.at("/data/quota").asInt());

        JsonNode edited = call(admin, "PUT", "/fawrs/platform/subuser/" + userId,
            "{\"nickName\":\"改名\",\"roleIds\":[" + ROLE_AGENT + "],\"tenantIds\":[\"" + TENANT_B + "\"],\"quota\":1}");
        assertEquals(200, edited.get("code").asInt(), "编辑失败：" + edited);
        JsonNode detail2 = call(admin, "GET", "/fawrs/platform/subuser/" + userId, null);
        assertEquals("改名", detail2.at("/data/nickName").asText());
        assertEquals(TENANT_B, detail2.at("/data/tenantIds/0").asText(), "范围已切换");
        assertEquals(1, detail2.at("/data/quota").asInt());

        JsonNode reset = call(admin, "PUT", "/fawrs/platform/subuser/" + userId + "/password", "{\"password\":\"abc12345\"}");
        assertEquals(200, reset.get("code").asInt());
        login("000000", "itpagD", "abc12345");

        JsonNode deleted = call(admin, "DELETE", "/fawrs/platform/subuser/" + userId, null);
        assertEquals(200, deleted.get("code").asInt(), "删除失败：" + deleted);
        MvcResult loginAfterDelete = mockMvc.perform(post("/auth/login")
                .header("clientid", ADMIN_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"tenantId\":\"000000\",\"username\":\"itpagD\",\"password\":\"abc12345\","
                    + "\"clientId\":\"" + ADMIN_CLIENT_ID + "\",\"grantType\":\"password\"}").getBytes(StandardCharsets.UTF_8)))
            .andReturn();
        assertNotEquals(200, readJson(loginAfterDelete).get("code").asInt(), "删除后应不可登录");
    }

    @Test
    @DisplayName("入参校验：无效角色/无效企业/无角色/缺字段均被拒；角色与企业选项可用")
    void validation() throws Exception {
        String admin = login("000000", "admin", "admin123");

        JsonNode badRole = call(admin, "POST", "/fawrs/platform/subuser",
            "{\"userName\":\"itpagX\",\"nickName\":\"测\",\"password\":\"123456\",\"roleIds\":[999999],\"tenantIds\":[]}");
        assertNotEquals(200, badRole.get("code").asInt(), "无效角色应拒绝：" + badRole);

        JsonNode badTenant = call(admin, "POST", "/fawrs/platform/subuser",
            "{\"userName\":\"itpagX\",\"nickName\":\"测\",\"password\":\"123456\",\"roleIds\":[" + ROLE_AGENT + "],\"tenantIds\":[\"999999\"]}");
        assertNotEquals(200, badTenant.get("code").asInt(), "无效企业应拒绝：" + badTenant);

        JsonNode noRole = call(admin, "POST", "/fawrs/platform/subuser",
            "{\"userName\":\"itpagX\",\"nickName\":\"测\",\"password\":\"123456\",\"roleIds\":[],\"tenantIds\":[]}");
        assertNotEquals(200, noRole.get("code").asInt(), "无角色应拒绝：" + noRole);

        JsonNode blank = call(admin, "POST", "/fawrs/platform/subuser",
            "{\"userName\":\"\",\"nickName\":\"\",\"password\":\"\",\"roleIds\":[" + ROLE_AGENT + "],\"tenantIds\":[]}");
        assertNotEquals(200, blank.get("code").asInt(), "缺字段应拒绝：" + blank);

        JsonNode roles = call(admin, "GET", "/fawrs/platform/subuser/role-options", null);
        assertTrue(roles.at("/data").size() >= 2, "角色选项含平台角色：" + roles);
        JsonNode tenants = call(admin, "GET", "/fawrs/platform/subuser/tenant-options", null);
        assertTrue(listContains(tenants, TENANT_A) && listContains(tenants, TENANT_B), "企业选项含种子企业：" + tenants);
    }
}
