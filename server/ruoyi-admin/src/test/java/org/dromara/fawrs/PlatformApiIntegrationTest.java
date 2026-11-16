package org.dromara.fawrs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.fawrs.billing.service.BillingParamService;
import org.dromara.fawrs.billing.service.BillingService;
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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 平台总后台集成测试：开户联动 / 手动充值审计 / 跨租户流水 / 运营报表 / 档位 CRUD / 配置中心 / 平台守卫
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class PlatformApiIntegrationTest {

    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String TENANT = "100001";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private BillingService billingService;
    @Autowired
    private BillingParamService billingParamService;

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

    private JsonNode call(String token, String method, String url, String body) throws Exception {
        var request = switch (method) {
            case "POST" -> post(url);
            case "PUT" -> put(url);
            default -> get(url);
        };
        request.headers(auth(token));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("开户联动：租户+管理员+计费账户+计费参数（继承默认）自动建成")
    void openTenant() throws Exception {
        String platform = login("000000", "admin", "admin123");
        String company = "集成测试批发商" + System.currentTimeMillis() % 100000;
        JsonNode opened = call(platform, "POST", "/fawrs/platform/tenant/open",
            "{\"companyName\":\"" + company + "\",\"contactUserName\":\"测试联系人\",\"contactPhone\":\"13900000000\","
                + "\"password\":\"123456\"}");
        assertEquals(200, opened.at("/code").asInt(), "开户失败：" + opened);
        String newTenantId = opened.at("/data/tenantId").asText();
        assertTrue(newTenantId != null && !newTenantId.isBlank(), "返回租户编号");
        String adminUsername = "admin@" + newTenantId;
        assertEquals(adminUsername, opened.at("/data/username").asText(), "企业主管理员账号使用固定命名规则");
        login("", adminUsername, "123456");

        // 计费账户 + 参数
        assertEquals(0, billingService.balance(newTenantId), "新户余额 0");
        assertEquals(100, billingParamService.resolve(newTenantId).alertThreshold(), "继承默认阈值");

        // 租户列表可见
        JsonNode list = call(platform, "GET", "/fawrs/platform/tenant/list", null);
        boolean found = false;
        for (JsonNode row : list.at("/data")) {
            if (newTenantId.equals(row.at("/tenantId").asText())) {
                found = true;
                assertEquals(0, row.at("/balance").asInt());
            }
        }
        assertTrue(found, "租户列表含新户");

        // V24：开户默认角色（ops/finance/agent）自动建成
        java.util.List<String> roleKeys = org.dromara.common.tenant.helper.TenantHelper.ignore(() -> {
            org.dromara.system.mapper.SysRoleMapper roleMapper = org.dromara.common.core.utils.SpringUtils.getBean(org.dromara.system.mapper.SysRoleMapper.class);
            return roleMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<org.dromara.system.domain.SysRole>()
                .eq(org.dromara.system.domain.SysRole::getTenantId, newTenantId))
                .stream().map(org.dromara.system.domain.SysRole::getRoleKey).sorted().toList();
        });
        assertTrue(roleKeys.contains("ops") && roleKeys.contains("finance") && roleKeys.contains("agent"),
            "默认角色 ops/finance/agent 应自动建成，实际：" + roleKeys);
    }

    @Test
    @DisplayName("开户可自定义管理员账号前缀，默认 admin 规则保持不变")
    void openTenantWithCustomAdminPrefix() throws Exception {
        String platform = login("000000", "admin", "admin123");
        String company = "自定义管理员企业" + System.currentTimeMillis() % 100000;
        JsonNode opened = call(platform, "POST", "/fawrs/platform/tenant/open",
            "{\"companyName\":\"" + company + "\",\"username\":\"boss\",\"password\":\"123456\"}");
        assertEquals(200, opened.at("/code").asInt(), "开户失败：" + opened);
        String newTenantId = opened.at("/data/tenantId").asText();
        String adminUsername = "boss@" + newTenantId;
        assertEquals(adminUsername, opened.at("/data/username").asText(), "管理员使用开户时填写的账号前缀");
        login("", adminUsername, "123456");
    }

    @Test
    @DisplayName("手动充值：流水含操作人审计；跨租户流水/运营报表可见")
    void manualRechargeAndOps() throws Exception {
        String platform = login("000000", "admin", "admin123");

        JsonNode recharged = call(platform, "POST", "/fawrs/platform/recharge/manual",
            "{\"tenantId\":\"" + TENANT + "\",\"qty\":500,\"remark\":\"线下收款测试\"}");
        assertEquals(200, recharged.at("/code").asInt(), "手动充值失败：" + recharged);
        assertEquals(500, recharged.at("/data/balance").asInt(), "充值后余额");
        assertTrue(recharged.at("/data/operator").asText().contains("admin"), "操作人审计");

        // 流水跨租户查询
        JsonNode flows = call(platform, "GET", "/fawrs/platform/flow/page?tenantId=" + TENANT + "&bizType=recharge_manual", null);
        assertEquals(500, flows.at("/rows/0/changeQty").asInt(), "流水件数");
        assertTrue(flows.at("/rows/0/operator").asText().contains("admin"), "流水操作人");

        // 运营报表
        JsonNode ops = call(platform, "GET", "/fawrs/platform/ops/stats", null);
        assertTrue(ops.at("/data/tenantCount").asInt() >= 1, "租户数");
        assertTrue(ops.at("/data/totalRechargedQty").asInt() >= 500, "累计充值");
        assertTrue(ops.at("/data/todayRechargedQty").asInt() >= 500, "今日充值");

        // 支付订单跨租户（空数据也应 200）
        JsonNode pays = call(platform, "GET", "/fawrs/platform/pay-order/page", null);
        assertEquals(200, pays.at("/code").asInt());

        // 停用/恢复
        assertEquals(200, call(platform, "PUT", "/fawrs/platform/tenant/" + TENANT + "/status/1", null).at("/code").asInt());
        assertEquals(200, call(platform, "PUT", "/fawrs/platform/tenant/" + TENANT + "/status/0", null).at("/code").asInt());
    }

    @Test
    @DisplayName("档位 CRUD + 上下架")
    void packageCrud() throws Exception {
        String platform = login("000000", "admin", "admin123");
        JsonNode added = call(platform, "POST", "/fawrs/platform/package",
            "{\"name\":\"测试档位\",\"buyQty\":100,\"giftQty\":10,\"price\":9.9,\"sort\":9}");
        assertEquals(200, added.at("/code").asInt(), "新增档位");

        JsonNode page = call(platform, "GET", "/fawrs/platform/package/page", null);
        long id = 0;
        for (JsonNode row : page.at("/rows")) {
            if ("测试档位".equals(row.at("/name").asText())) {
                id = row.at("/id").asLong();
            }
        }
        assertTrue(id > 0, "档位已入库");

        assertEquals(200, call(platform, "PUT", "/fawrs/platform/package",
            "{\"id\":" + id + ",\"name\":\"测试档位改\",\"buyQty\":200,\"giftQty\":20,\"price\":19.9,\"sort\":9}")
            .at("/code").asInt(), "编辑档位");
        assertEquals(200, call(platform, "PUT", "/fawrs/platform/package/status/" + id + "/1", null).at("/code").asInt(), "下架");
        assertEquals(200, call(platform, "PUT", "/fawrs/platform/package/status/" + id + "/0", null).at("/code").asInt(), "上架");
    }

    @Test
    @DisplayName("配置中心：键值读写 + 集成状态看板")
    void configCenter() throws Exception {
        String platform = login("000000", "admin", "admin123");
        JsonNode overview = call(platform, "GET", "/fawrs/platform/config", null);
        assertEquals(200, overview.at("/code").asInt());
        assertTrue(overview.at("/data/configs").size() >= 5, "平台配置项");
        assertEquals("mock", overview.at("/data/integrations/pay/provider").asText(), "支付 mock");

        // 修改阈值范围 → 租户自调按新范围校验
        assertEquals(200, call(platform, "PUT", "/fawrs/platform/config/billing.threshold.max",
            "{\"value\":\"600\"}").at("/code").asInt());
        billingParamService.updateThreshold(TENANT, 550);
        assertEquals(550, billingParamService.resolve(TENANT).alertThreshold(), "新范围生效");
        // 还原
        call(platform, "PUT", "/fawrs/platform/config/billing.threshold.max", "{\"value\":\"500\"}");
    }

    @Test
    @DisplayName("平台守卫：批发商管理员访问总后台全拒")
    void guardReject() throws Exception {
        String wholesaler = login(TENANT, "csa", "123456");
        JsonNode list = call(wholesaler, "GET", "/fawrs/platform/tenant/list", null);
        assertTrue(list.at("/code").asInt() != 200, "租户列表拒绝");
        JsonNode recharge = call(wholesaler, "POST", "/fawrs/platform/recharge/manual",
            "{\"tenantId\":\"" + TENANT + "\",\"qty\":1}");
        assertTrue(recharge.at("/code").asInt() != 200, "手动充值拒绝");
        JsonNode config = call(wholesaler, "GET", "/fawrs/platform/config", null);
        assertTrue(config.at("/code").asInt() != 200, "配置中心拒绝");
    }
}
