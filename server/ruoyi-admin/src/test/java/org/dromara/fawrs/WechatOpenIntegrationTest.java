package org.dromara.fawrs;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.wechatopen.domain.WechatOpenAuthorizer;
import org.dromara.fawrs.wechatopen.mapper.WechatOpenAuthorizerMapper;
import org.dromara.fawrs.wechatopen.service.WechatOpenCrypto;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * M5 微信第三方平台代发集成测试：品牌互斥/Mock 授权全流程/AES 加密留证/ext.json 渲染/发布状态机/越权
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class WechatOpenIntegrationTest {

    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String STORE_CLIENT_ID = "fawrsapp";
    private static final String PLATFORM = "000000";
    private static final String TENANT_A = "100001";
    private static final String TENANT_B = "100002";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private WechatOpenAuthorizerMapper authorizerMapper;
    @Autowired
    private WechatOpenCrypto crypto;

    @Test
    @DisplayName("品牌配置→门店端两租户品牌互斥→Mock 授权全流程（AES 留证）→ext.json→发布状态机→越权 403")
    void wechatOpenFullFlow() throws Exception {
        String platformToken = login(PLATFORM, "admin", "admin123");

        // 1. 平台为两租户配置品牌 → 门店端品牌下发互斥（A/B 各自品牌，无参回退平台默认）
        assertEquals(200, call(platformToken, "PUT", "/fawrs/platform/wechatopen/brand/" + TENANT_A,
            "{\"brandName\":\"飞跃鞋贸\",\"logo\":\"https://img.example.com/fy.png\",\"themeColor\":\"#E6A23C\"}").get("code").asInt());
        assertEquals(200, call(platformToken, "PUT", "/fawrs/platform/wechatopen/brand/" + TENANT_B,
            "{\"brandName\":\"宏运批发\",\"logo\":\"\",\"themeColor\":\"#67C23A\"}").get("code").asInt());

        JsonNode brandA = storeBrand(TENANT_A);
        assertEquals("飞跃鞋贸", brandA.at("/data/platformName").asText(), "A 租户品牌：" + brandA);
        assertEquals("#E6A23C", brandA.at("/data/themeColor").asText());
        JsonNode brandB = storeBrand(TENANT_B);
        assertEquals("宏运批发", brandB.at("/data/platformName").asText(), "B 租户品牌：" + brandB);
        assertEquals("#67C23A", brandB.at("/data/themeColor").asText());
        JsonNode brandDefault = storeBrand(null);
        assertEquals("博翔零售快速报销售系统", brandDefault.at("/data/platformName").asText(), "无参应回退平台品牌：" + brandDefault);

        // 2. Mock 授权全流程：预授权 → 错误预授权码被拒 → 正确授权 → AES 加密留证 → 视图脱敏
        JsonNode preauth = call(platformToken, "POST", "/fawrs/platform/wechatopen/preauth/" + TENANT_A, null);
        assertEquals(200, preauth.get("code").asInt(), "预授权失败：" + preauth);
        String url = preauth.at("/data/url").asText();
        String preAuthCode = preauth.at("/data/preAuthCode").asText();
        assertTrue(url.startsWith("mock://wechatopen/preauth") && url.contains(preAuthCode), "预授权链接：" + url);

        JsonNode badAuth = call(platformToken, "POST", "/fawrs/platform/wechatopen/mock-authorize/" + TENANT_A,
            "{\"preAuthCode\":\"WRONG-CODE\"}");
        assertEquals(500, badAuth.get("code").asInt(), "错误预授权码应失败：" + badAuth);

        JsonNode auth = call(platformToken, "POST", "/fawrs/platform/wechatopen/mock-authorize/" + TENANT_A,
            "{\"preAuthCode\":\"" + preAuthCode + "\"}");
        assertEquals(200, auth.get("code").asInt(), "Mock 授权失败：" + auth);
        assertTrue(auth.at("/data/authorized").asBoolean(), "应已授权：" + auth);
        String appid = auth.at("/data/authorizerAppid").asText();
        assertTrue(appid.startsWith("wxMOCK"), "授权方 appid：" + appid);
        String masked = auth.at("/data/accessTokenMasked").asText();
        assertTrue(masked.contains("****"), "token 应脱敏：" + masked);

        // AES 留证：库内密文 ≠ 明文，且可解密回原文
        WechatOpenAuthorizer row = TenantHelper.ignore(() -> authorizerMapper.selectOne(
            new LambdaQueryWrapper<WechatOpenAuthorizer>().eq(WechatOpenAuthorizer::getTenantId, TENANT_A)));
        assertNotEquals(true, row.getAccessToken().startsWith("MOCK-ACC"), "库内应为密文：" + row.getAccessToken());
        String plain = crypto.decrypt(row.getAccessToken());
        assertTrue(plain.startsWith("MOCK-ACC"), "应可解密回明文：" + plain);

        // 3. 微信事件接收（免登录）：ticket 托管 + 取消授权
        MvcResult ticket = mockMvc.perform(post("/fawrs/wechatopen/notify")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"InfoType\":\"component_verify_ticket\",\"ComponentVerifyTicket\":\"TICKET-123\"}"
                    .getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        assertEquals("success", ticket.getResponse().getContentAsString(), "ticket 接收");

        // 4. ext.json 渲染（含租户标识/品牌/授权方 appid/apiBase）
        JsonNode ext = call(platformToken, "GET", "/fawrs/platform/wechatopen/ext-json/" + TENANT_A, null);
        String extJson = ext.at("/data/extJson").asText();
        assertTrue(extJson.contains("\"tenantId\": \"" + TENANT_A + "\""), "ext.json 租户标识：" + extJson);
        assertTrue(extJson.contains("\"brandName\": \"飞跃鞋贸\""), "ext.json 品牌：" + extJson);
        assertTrue(extJson.contains("\"extAppid\": \"" + appid + "\""), "ext.json appid：" + extJson);
        assertTrue(extJson.contains("\"themeColor\": \"#E6A23C\""), "ext.json 主题色：" + extJson);

        // 5. 发布状态机：commit→draft(v1.0.0)→submit-audit→auditing→publish→released；再迭代 v1.0.1→驳回→再提审→发布
        JsonNode commit = call(platformToken, "POST", "/fawrs/platform/wechatopen/release/commit/" + TENANT_A, null);
        assertEquals("draft", commit.at("/data/status").asText(), "草稿状态：" + commit);
        assertEquals("1.0.0", commit.at("/data/version").asText(), "首个版本号：" + commit);
        assertTrue(commit.at("/data/extJson").asText().contains("飞跃鞋贸"), "草稿应存 ext_json");

        JsonNode audit = call(platformToken, "POST", "/fawrs/platform/wechatopen/release/submit-audit/" + TENANT_A, null);
        assertEquals("auditing", audit.at("/data/status").asText());
        assertTrue(audit.at("/data/auditId").asText().startsWith("MOCK-AUDIT-"));

        JsonNode publish = call(platformToken, "POST", "/fawrs/platform/wechatopen/release/publish/" + TENANT_A, null);
        assertEquals("released", publish.at("/data/status").asText(), "发布状态：" + publish);
        assertFalse(publish.at("/data/releaseTime").isNull(), "发布时间应落库");

        JsonNode commit2 = call(platformToken, "POST", "/fawrs/platform/wechatopen/release/commit/" + TENANT_A, null);
        assertEquals("1.0.1", commit2.at("/data/version").asText(), "版本号应递增：" + commit2);
        call(platformToken, "POST", "/fawrs/platform/wechatopen/release/submit-audit/" + TENANT_A, null);
        JsonNode reject = call(platformToken, "POST", "/fawrs/platform/wechatopen/release/reject/" + TENANT_A,
            "{\"reason\":\"类目资质待补充\"}");
        assertEquals("rejected", reject.at("/data/status").asText(), "驳回状态：" + reject);
        assertEquals("类目资质待补充", reject.at("/data/rejectReason").asText());

        JsonNode audit2 = call(platformToken, "POST", "/fawrs/platform/wechatopen/release/submit-audit/" + TENANT_A, null);
        assertEquals("auditing", audit2.at("/data/status").asText(), "驳回后应可再提审");
        JsonNode publish2 = call(platformToken, "POST", "/fawrs/platform/wechatopen/release/publish/" + TENANT_A, null);
        assertEquals("released", publish2.at("/data/status").asText());

        // 6. 取消授权事件 → 再提交草稿报「未授权」；解绑接口同效
        MvcResult unauth = mockMvc.perform(post("/fawrs/wechatopen/notify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"InfoType\":\"unauthorized\",\"AuthorizerAppid\":\"" + appid + "\"}")
                    .getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        assertEquals("success", unauth.getResponse().getContentAsString());
        JsonNode commitDenied = call(platformToken, "POST", "/fawrs/platform/wechatopen/release/commit/" + TENANT_A, null);
        assertEquals(500, commitDenied.get("code").asInt(), "取消授权后提交草稿应失败：" + commitDenied);
        assertTrue(commitDenied.get("msg").asText().contains("未授权"), "报错信息：" + commitDenied);

        // 7. 批发商越权访问平台代发接口 → 403
        String csaToken = login(TENANT_A, "csa", "123456");
        JsonNode forbidden = call(csaToken, "GET", "/fawrs/platform/wechatopen/authorizer/" + TENANT_A, null);
        assertEquals(403, forbidden.get("code").asInt(), "批发商访问平台代发应 403：" + forbidden);
    }

    private JsonNode storeBrand(String tenantId) throws Exception {
        String url = "/store-api/auth/brand" + (tenantId == null ? "" : "?tenantId=" + tenantId);
        MvcResult result = mockMvc.perform(get(url).header("clientid", STORE_CLIENT_ID))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = readJson(result);
        assertEquals(200, root.get("code").asInt(), "品牌下发失败：" + root);
        return root;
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

    private JsonNode call(String token, String method, String url, String body) throws Exception {
        var request = switch (method) {
            case "POST" -> post(url);
            case "PUT" -> put(url);
            case "DELETE" -> delete(url);
            default -> get(url);
        };
        request.headers(auth(token));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body.getBytes(StandardCharsets.UTF_8));
        }
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        return readJson(result);
    }

    private HttpHeaders auth(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("clientid", ADMIN_CLIENT_ID);
        headers.add("Authorization", "Bearer " + token);
        return headers;
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
