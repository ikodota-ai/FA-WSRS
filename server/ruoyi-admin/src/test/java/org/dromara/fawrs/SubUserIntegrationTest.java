package org.dromara.fawrs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 子账号与数据范围集成测试（M11-11.1）
 * 种子：租户A(100001) 商家M001/门店S001 + 商家M002/门店S002 + 受限角色 900101（菜单=商家/门店/销售查询）
 * 矩阵：主管理员全量 / 商家级范围 / 门店级范围 / 空范围 / 自动授权 / 主管理员保护 / 功能权限闸 / CRUD / 越权校验
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-subuser-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-subuser-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class SubUserIntegrationTest {

    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String STORE_CLIENT_ID = "fawrsapp";
    private static final long ROLE_AGENT = 900101L;
    private static final long MERCHANT1 = 900001L;
    private static final long STORE1 = 900001L;
    private static final long MERCHANT2 = 900003L;
    private static final long STORE2 = 900003L;
    private static final long CSA_USER = 900001L;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    // ---------- 基础工具 ----------

    private String adminLogin(String username, String password) throws Exception {
        String loginUsername = username.startsWith("itag") && !username.contains("@") ? username + "@100001" : username;
        MvcResult result = mockMvc.perform(post("/auth/login")
                .header("clientid", ADMIN_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"tenantId\":\"\",\"username\":\"" + loginUsername + "\",\"password\":\"" + password
                    + "\",\"clientId\":\"" + ADMIN_CLIENT_ID + "\",\"grantType\":\"password\"}").getBytes(StandardCharsets.UTF_8)))
            .andReturn();
        JsonNode root = readJson(result);
        assertEquals(200, root.get("code").asInt(), "登录失败：" + root);
        return root.at("/data/access_token").asText();
    }

    private String storeLogin(String code) throws Exception {
        MvcResult result = mockMvc.perform(post("/store-api/auth/login")
                .header("clientid", STORE_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"identity\":\"store\",\"code\":\"" + code + "\",\"password\":\"123456\"}").getBytes(StandardCharsets.UTF_8)))
            .andReturn();
        JsonNode root = readJson(result);
        assertEquals(200, root.get("code").asInt(), "门店登录失败：" + root);
        return root.at("/data/access_token").asText();
    }

    private JsonNode call(String token, String clientId, String method, String url, String body) throws Exception {
        var request = switch (method) {
            case "POST" -> post(url);
            case "PUT" -> put(url);
            case "DELETE" -> delete(url);
            default -> get(url);
        };
        request.header("clientid", clientId);
        request.header("Authorization", "Bearer " + token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body.getBytes(StandardCharsets.UTF_8));
        }
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        return readJson(result);
    }

    private JsonNode adminCall(String token, String method, String url, String body) throws Exception {
        return call(token, ADMIN_CLIENT_ID, method, url, body);
    }

    private long submitOrder(String storeCode, String requestId) throws Exception {
        String token = storeLogin(storeCode);
        JsonNode resp = call(token, STORE_CLIENT_ID, "POST", "/store-api/sale/submit",
            "{\"requestId\":\"" + requestId + "\",\"items\":[{\"barcode\":\"690000000001\",\"qty\":1}]}");
        assertEquals(200, resp.get("code").asInt(), storeCode + " 下单失败：" + resp);
        return resp.at("/data/orderId").asLong();
    }

    private long createSubUser(String adminToken, String userName, String merchantIds, String storeIds) throws Exception {
        JsonNode resp = adminCall(adminToken, "POST", "/fawrs/subuser",
            "{\"userName\":\"" + userName + "\",\"nickName\":\"测试\" ,\"password\":\"123456\","
                + "\"roleIds\":[" + ROLE_AGENT + "],\"merchantIds\":" + merchantIds + ",\"storeIds\":" + storeIds + "}");
        assertEquals(200, resp.get("code").asInt(), "创建子账号失败：" + resp);
        long userId = resp.get("data").asLong();
        JsonNode detail = adminCall(adminToken, "GET", "/fawrs/subuser/" + userId, null);
        assertEquals(userName + "@100001", detail.at("/data/userName").asText(), "企业员工账号自动追加租户编号");
        return userId;
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    // ---------- 测试矩阵 ----------

    @Test
    @DisplayName("主管理员：全量可见（两商家/两门店/两订单）")
    void adminSeesAll() throws Exception {
        String csa = adminLogin("csa", "123456");
        JsonNode merchants = adminCall(csa, "GET", "/fawrs/org/merchant/list?pageNum=1&pageSize=20", null);
        assertEquals(2, merchants.at("/rows").size(), "商家全量：" + merchants);
        JsonNode stores = adminCall(csa, "GET", "/fawrs/org/store/list?pageNum=1&pageSize=20", null);
        assertEquals(2, stores.at("/rows").size(), "门店全量：" + stores);

        submitOrder("S001", "sub-admin-1");
        submitOrder("S002", "sub-admin-2");
        JsonNode orders = adminCall(csa, "GET", "/fawrs/sale/list?pageNum=1&pageSize=20", null);
        assertEquals(2, orders.at("/rows").size(), "订单全量：" + orders);

        JsonNode workbench = adminCall(csa, "GET", "/fawrs/workbench/stats", null);
        assertEquals(2, workbench.at("/data/merchantCount").asInt(), "工作台商家计数全量");
    }

    @Test
    @DisplayName("商家级范围：只见授权商家全链数据；越权详情 403；无菜单权限接口 403")
    void merchantScope() throws Exception {
        String csa = adminLogin("csa", "123456");
        long order1 = submitOrder("S001", "sub-ms-1");
        long order2 = submitOrder("S002", "sub-ms-2");
        long userId = createSubUser(csa, "itagA", "[" + MERCHANT1 + "]", "[]");
        String agent = adminLogin("itagA", "123456");

        JsonNode merchants = adminCall(agent, "GET", "/fawrs/org/merchant/list?pageNum=1&pageSize=20", null);
        assertEquals(1, merchants.at("/rows").size(), "只见授权商家：" + merchants);
        assertEquals(MERCHANT1, merchants.at("/rows/0/id").asLong());

        JsonNode stores = adminCall(agent, "GET", "/fawrs/org/store/list?pageNum=1&pageSize=20", null);
        assertEquals(1, stores.at("/rows").size(), "只见授权商家门店：" + stores);
        assertEquals(STORE1, stores.at("/rows/0/id").asLong());

        JsonNode orders = adminCall(agent, "GET", "/fawrs/sale/list?pageNum=1&pageSize=20", null);
        assertEquals(1, orders.at("/rows").size(), "只见授权商家订单：" + orders);
        assertEquals(order1, orders.at("/rows/0/id").asLong());

        // 越权：商家详情 / 门店详情 / 他人订单详情
        assertNotEquals(200, adminCall(agent, "GET", "/fawrs/org/merchant/" + MERCHANT2, null).get("code").asInt(), "商家越权应为错误");
        assertNotEquals(200, adminCall(agent, "GET", "/fawrs/org/store/" + STORE2, null).get("code").asInt(), "门店越权应为错误");
        assertNotEquals(200, adminCall(agent, "GET", "/fawrs/sale/" + order2, null).get("code").asInt(), "订单越权应为错误");
        assertEquals(200, adminCall(agent, "GET", "/fawrs/sale/" + order1, null).get("code").asInt(), "自有订单可见");

        // 功能权限闸：角色无计费/子账号/报表菜单 → 403
        assertEquals(403, adminCall(agent, "GET", "/fawrs/billing/overview", null).get("code").asInt(), "无计费菜单应 403");
        assertEquals(403, adminCall(agent, "GET", "/fawrs/subuser/page", null).get("code").asInt(), "无子账号菜单应 403");
        assertEquals(403, adminCall(agent, "GET", "/fawrs/report/trend", null).get("code").asInt(), "无报表菜单应 403");
    }

    @Test
    @DisplayName("门店级范围：授权门店可见；所属商家在列表可见但其他门店/订单不可见")
    void storeScope() throws Exception {
        String csa = adminLogin("csa", "123456");
        submitOrder("S001", "sub-ss-1");
        long order2 = submitOrder("S002", "sub-ss-2");
        long userId = createSubUser(csa, "itagB", "[]", "[" + STORE2 + "]");
        String agent = adminLogin("itagB", "123456");

        JsonNode merchants = adminCall(agent, "GET", "/fawrs/org/merchant/list?pageNum=1&pageSize=20", null);
        assertEquals(1, merchants.at("/rows").size(), "授权门店所属商家在商家列表可见：" + merchants);
        assertEquals(MERCHANT2, merchants.at("/rows/0/id").asLong());

        JsonNode stores = adminCall(agent, "GET", "/fawrs/org/store/list?pageNum=1&pageSize=20", null);
        assertEquals(1, stores.at("/rows").size(), "仅授权门店可见：" + stores);
        assertEquals(STORE2, stores.at("/rows/0/id").asLong());

        JsonNode orders = adminCall(agent, "GET", "/fawrs/sale/list?pageNum=1&pageSize=20", null);
        assertEquals(1, orders.at("/rows").size(), "仅授权门店订单：" + orders);
        assertEquals(order2, orders.at("/rows/0/id").asLong());

        assertNotEquals(200, adminCall(agent, "GET", "/fawrs/org/store/" + STORE1, null).get("code").asInt(), "他店详情越权");
    }

    @Test
    @DisplayName("空范围：什么都看不到（空≠全部）")
    void emptyScope() throws Exception {
        String csa = adminLogin("csa", "123456");
        submitOrder("S001", "sub-es-1");
        createSubUser(csa, "itagC", "[]", "[]");
        String agent = adminLogin("itagC", "123456");

        JsonNode merchants = adminCall(agent, "GET", "/fawrs/org/merchant/list?pageNum=1&pageSize=20", null);
        assertEquals(0, merchants.at("/rows").size(), "空范围商家为空：" + merchants);
        JsonNode stores = adminCall(agent, "GET", "/fawrs/org/store/list?pageNum=1&pageSize=20", null);
        assertEquals(0, stores.at("/rows").size(), "空范围门店为空：" + stores);
        JsonNode orders = adminCall(agent, "GET", "/fawrs/sale/list?pageNum=1&pageSize=20", null);
        assertEquals(0, orders.at("/rows").size(), "空范围订单为空：" + orders);
        JsonNode workbench = adminCall(agent, "GET", "/fawrs/workbench/stats", null);
        assertEquals(0, workbench.at("/data/merchantCount").asInt(), "工作台商家计数为 0");
    }

    @Test
    @DisplayName("自动授权：受限子账号新建商家后自己立即可见")
    void autoGrantOnMerchantCreate() throws Exception {
        String csa = adminLogin("csa", "123456");
        createSubUser(csa, "itagA", "[" + MERCHANT1 + "]", "[]");
        String agent = adminLogin("itagA", "123456");

        JsonNode created = adminCall(agent, "POST", "/fawrs/org/merchant",
            "{\"code\":\"MIT01\",\"username\":\"owner\",\"name\":\"自建商家\",\"password\":\"123456\"}");
        assertEquals(200, created.get("code").asInt(), "子账号建商家失败：" + created);
        assertEquals("owner@MIT01", created.at("/data").asText(), "商家老板账号自动追加商家编号后缀");

        MvcResult merchantLogin = mockMvc.perform(post("/store-api/auth/login")
                .header("clientid", STORE_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identity\":\"merchant\",\"code\":\"owner@MIT01\",\"password\":\"123456\"}")
            ).andExpect(status().isOk()).andReturn();
        assertEquals(200, readJson(merchantLogin).at("/code").asInt(), "商家老板应使用完整账号登录：" + readJson(merchantLogin));

        JsonNode merchants = adminCall(agent, "GET", "/fawrs/org/merchant/list?pageNum=1&pageSize=20", null);
        assertEquals(2, merchants.at("/rows").size(), "自建商家自动授权可见：" + merchants);
        boolean found = false;
        long createdMerchantId = -1;
        for (JsonNode row : merchants.at("/rows")) {
            if ("MIT01".equals(row.at("/code").asText())) {
                found = true;
                createdMerchantId = row.at("/id").asLong();
                assertEquals("owner@MIT01", row.at("/username").asText());
            }
        }
        assertTrue(found, "列表含自建商家");

        JsonNode edited = adminCall(agent, "PUT", "/fawrs/org/merchant",
            "{\"id\":" + createdMerchantId + ",\"code\":\"MIT01\",\"username\":\"changed@MIT01\",\"name\":\"自建商家\"}");
        assertEquals(200, edited.at("/code").asInt(), "编辑商家基础资料失败：" + edited);
        JsonNode merchantDetail = adminCall(agent, "GET", "/fawrs/org/merchant/" + createdMerchantId, null);
        assertEquals("owner@MIT01", merchantDetail.at("/data/username").asText(), "老板登录账号创建后不可修改");
    }

    @Test
    @DisplayName("主管理员保护：不可停用/删除/改角色；列表标记 adminRole")
    void adminProtection() throws Exception {
        String csa = adminLogin("csa", "123456");

        JsonNode page = adminCall(csa, "GET", "/fawrs/subuser/page?pageNum=1&pageSize=20", null);
        boolean foundAdmin = false;
        for (JsonNode row : page.at("/rows")) {
            if (row.at("/userId").asLong() == CSA_USER) {
                foundAdmin = true;
                assertTrue(row.at("/adminRole").asBoolean(), "主管理员标记");
                assertEquals("全部商家", row.at("/scopeSummary").asText(), "主管理员范围摘要");
            }
        }
        assertTrue(foundAdmin, "列表含主管理员：" + page);

        JsonNode status = adminCall(csa, "PUT", "/fawrs/subuser/" + CSA_USER + "/status/1", null);
        assertNotEquals(200, status.get("code").asInt(), "主管理员不可停用：" + status);
        JsonNode deleted = adminCall(csa, "DELETE", "/fawrs/subuser/" + CSA_USER, null);
        assertNotEquals(200, deleted.get("code").asInt(), "主管理员不可删除：" + deleted);
        JsonNode editRoles = adminCall(csa, "PUT", "/fawrs/subuser/" + CSA_USER,
            "{\"nickName\":\"企业A管理员\",\"roleIds\":[" + ROLE_AGENT + "]}");
        assertNotEquals(200, editRoles.get("code").asInt(), "主管理员角色不可改：" + editRoles);
    }

    @Test
    @DisplayName("CRUD 闭环：创建→回显→改范围→重置密码→删除后不可登录")
    void crudRoundTrip() throws Exception {
        String csa = adminLogin("csa", "123456");
        long userId = createSubUser(csa, "itagD", "[" + MERCHANT1 + "]", "[]");

        JsonNode detail = adminCall(csa, "GET", "/fawrs/subuser/" + userId, null);
        assertEquals("itagD@100001", detail.at("/data/userName").asText());
        assertEquals(ROLE_AGENT, detail.at("/data/roleIds/0").asLong());
        assertEquals(MERCHANT1, detail.at("/data/merchantIds/0").asLong());

        JsonNode edited = adminCall(csa, "PUT", "/fawrs/subuser/" + userId,
            "{\"nickName\":\"改名\",\"roleIds\":[" + ROLE_AGENT + "],\"merchantIds\":[" + MERCHANT2 + "],\"storeIds\":[]}");
        assertEquals(200, edited.get("code").asInt(), "编辑失败：" + edited);
        JsonNode detail2 = adminCall(csa, "GET", "/fawrs/subuser/" + userId, null);
        assertEquals("改名", detail2.at("/data/nickName").asText());
        assertEquals(MERCHANT2, detail2.at("/data/merchantIds/0").asLong(), "范围已切换");

        JsonNode reset = adminCall(csa, "PUT", "/fawrs/subuser/" + userId + "/password", "{\"password\":\"abc12345\"}");
        assertEquals(200, reset.get("code").asInt());
        adminLogin("itagD", "abc12345");

        JsonNode deleted = adminCall(csa, "DELETE", "/fawrs/subuser/" + userId, null);
        assertEquals(200, deleted.get("code").asInt(), "删除失败：" + deleted);
        MvcResult loginAfterDelete = mockMvc.perform(post("/auth/login")
                .header("clientid", ADMIN_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"tenantId\":\"100001\",\"username\":\"itagD@100001\",\"password\":\"abc12345\","
                    + "\"clientId\":\"" + ADMIN_CLIENT_ID + "\",\"grantType\":\"password\"}").getBytes(StandardCharsets.UTF_8)))
            .andReturn();
        assertNotEquals(200, readJson(loginAfterDelete).get("code").asInt(), "删除后应不可登录");
    }

    @Test
    @DisplayName("越权校验：跨企业角色/无效授权目标被拒绝；无角色创建被拒绝")
    void validation() throws Exception {
        String csa = adminLogin("csa", "123456");

        JsonNode badRole = adminCall(csa, "POST", "/fawrs/subuser",
            "{\"userName\":\"itagX\",\"nickName\":\"测\",\"password\":\"123456\",\"roleIds\":[999999],\"merchantIds\":[],\"storeIds\":[]}");
        assertNotEquals(200, badRole.get("code").asInt(), "无效角色应拒绝：" + badRole);

        JsonNode badMerchant = adminCall(csa, "POST", "/fawrs/subuser",
            "{\"userName\":\"itagX\",\"nickName\":\"测\",\"password\":\"123456\",\"roleIds\":[" + ROLE_AGENT + "],\"merchantIds\":[999999],\"storeIds\":[]}");
        assertNotEquals(200, badMerchant.get("code").asInt(), "无效商家应拒绝：" + badMerchant);

        JsonNode noRole = adminCall(csa, "POST", "/fawrs/subuser",
            "{\"userName\":\"itagX\",\"nickName\":\"测\",\"password\":\"123456\",\"roleIds\":[],\"merchantIds\":[],\"storeIds\":[]}");
        assertNotEquals(200, noRole.get("code").asInt(), "无角色应拒绝：" + noRole);

        JsonNode shortMerchantCode = adminCall(csa, "POST", "/fawrs/org/merchant",
            "{\"code\":\"A123\",\"username\":\"owner\",\"name\":\"短编号商家\",\"password\":\"123456\"}");
        assertNotEquals(200, shortMerchantCode.get("code").asInt(), "新商家编号少于5位应拒绝：" + shortMerchantCode);
        assertTrue(shortMerchantCode.at("/msg").asText().contains("至少 5 位"), shortMerchantCode.toString());

        // 角色选项与范围树接口
        JsonNode roles = adminCall(csa, "GET", "/fawrs/subuser/role-options", null);
        assertTrue(roles.at("/data").size() >= 2, "角色选项含企业管理员+测试代理商：" + roles);
        JsonNode tree = adminCall(csa, "GET", "/fawrs/subuser/scope-tree", null);
        assertEquals(2, tree.at("/data").size(), "范围树两商家：" + tree);
        assertEquals(1, tree.at("/data/0/children").size(), "每商家一门店");
    }
}
