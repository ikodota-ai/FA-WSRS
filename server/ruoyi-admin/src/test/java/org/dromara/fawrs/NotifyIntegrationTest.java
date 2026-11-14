package org.dromara.fawrs;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.fawrs.notify.domain.NotifyLog;
import org.dromara.fawrs.notify.mapper.NotifyLogMapper;
import org.dromara.fawrs.notify.service.NotifyService;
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
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * M5 通知体系集成测试：接收人配置/余额不足/充值成功/欠费三场景留痕/无接收人失败/重发/越权
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class NotifyIntegrationTest {

    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String STORE_CLIENT_ID = "fawrsapp";
    private static final String PLATFORM = "000000";
    private static final String TENANT = "100001";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private NotifyService notifyService;
    @Autowired
    private NotifyLogMapper notifyLogMapper;

    @Test
    @DisplayName("接收人配置→欠费/余额不足/充值成功三场景双通道留痕→无接收人失败→重发成功→越权拒")
    void notifyFullFlow() throws Exception {
        String platformToken = login(PLATFORM, "admin", "admin123", ADMIN_CLIENT_ID);

        // 1. 平台配置租户接收人（openid + 手机号）→ 租户侧可查看
        JsonNode save = call(platformToken, "PUT", "/fawrs/platform/notify/receiver/" + TENANT,
            "{\"notifyOpenid\":\"oTEST_OPENID_001\",\"notifyPhone\":\"13811112222\"}");
        assertEquals(200, save.get("code").asInt(), "配置接收人失败：" + save);
        String csaToken = login(TENANT, "csa", "123456", ADMIN_CLIENT_ID);
        JsonNode receiver = call(csaToken, "GET", "/fawrs/notify/receiver", null);
        assertEquals("oTEST_OPENID_001", receiver.at("/data/notifyOpenid").asText(), "租户应看到接收人：" + receiver);

        // 2. 欠费场景：报单 2 件（余额 0 → -2 < 0）→ arrears 双通道留痕
        String storeToken = storeLogin();
        JsonNode sale = callStore(storeToken, "{\"requestId\":\"notify-1\",\"items\":[{\"barcode\":\"690000000001\",\"qty\":2}]}");
        assertEquals(200, sale.get("code").asInt(), "报单失败：" + sale);
        List<NotifyLog> arrears = awaitLogs(TENANT, NotifyLog.SCENE_ARREARS, 2);
        assertTrue(arrears.stream().anyMatch(row -> NotifyLog.CHANNEL_WECHAT_MP.equals(row.getChannel())
            && "oTEST_OPENID_001".equals(row.getTarget()) && "0".equals(row.getStatus())), "公众号通道欠费留痕：" + arrears);
        assertTrue(arrears.stream().anyMatch(row -> NotifyLog.CHANNEL_ALIYUN_SMS.equals(row.getChannel())
            && "13811112222".equals(row.getTarget()) && "SMS_ARREARS".equals(row.getTemplateCode())), "短信通道欠费留痕：" + arrears);

        // 3. 充值成功场景：平台手动充值 +50 → recharge_success 留痕（参数含 qty/balance）
        JsonNode manual = call(platformToken, "POST", "/fawrs/platform/recharge/manual",
            "{\"tenantId\":\"" + TENANT + "\",\"qty\":50,\"remark\":\"测试充值\"}");
        assertEquals(200, manual.get("code").asInt(), "手动充值失败：" + manual);
        List<NotifyLog> rechargeLogs = awaitLogs(TENANT, NotifyLog.SCENE_RECHARGE_SUCCESS, 2);
        assertTrue(rechargeLogs.get(0).getParams().contains("\"qty\":\"50\""), "充值参数应含 qty=50：" + rechargeLogs.get(0).getParams());

        // 4. 余额不足场景：余额 48 ≤ 阈值 100，再报 1 件 → low_balance 留痕
        JsonNode sale2 = callStore(storeToken, "{\"requestId\":\"notify-2\",\"items\":[{\"barcode\":\"690000000001\",\"qty\":1}]}");
        assertEquals(200, sale2.get("code").asInt());
        awaitLogs(TENANT, NotifyLog.SCENE_LOW_BALANCE, 2);

        // 5. 无接收人失败留痕 → 平台补配 → 重发成功（retry_count 递增）
        notifyService.send("999999", NotifyLog.SCENE_ARREARS, Map.of("balance", "-5", "threshold", "100"));
        List<NotifyLog> failLogs = awaitLogs("999999", NotifyLog.SCENE_ARREARS, 1);
        NotifyLog failLog = failLogs.get(0);
        assertEquals("1", failLog.getStatus(), "无接收人应记失败：" + failLog);
        assertTrue(failLog.getError().contains("未配置通知接收人"), "失败原因：" + failLog.getError());

        notifyService.saveReceiver("999999", null, "13800000000");
        JsonNode resend = call(platformToken, "POST", "/fawrs/platform/notify/resend/" + failLog.getId(), null);
        assertEquals(200, resend.get("code").asInt(), "重发失败：" + resend);
        NotifyLog resent = notifyLogMapper.selectById(failLog.getId());
        assertEquals("0", resent.getStatus(), "重发应成功：" + resent);
        assertEquals(1, resent.getRetryCount(), "重发次数应递增");
        assertEquals("13800000000", resent.getTarget());

        // 6. 租户重发他租户日志 → 403
        JsonNode forbidden = call(csaToken, "POST", "/fawrs/notify/resend/" + failLog.getId(), null);
        assertEquals(403, forbidden.get("code").asInt(), "越权重发应 403：" + forbidden);
        assertThrows(Exception.class,
            () -> notifyService.resend(failLog.getId(), "100002"), "服务层越权也应拒绝");

        // 7. 批发商分页只看本租户
        JsonNode page = call(csaToken, "GET", "/fawrs/notify/page?pageNum=1&pageSize=50", null);
        assertTrue(page.get("rows").size() >= 6, "本租户通知记录应 ≥6：" + page);
        assertTrue(page.toString().contains("999999") == false, "不应看到他租户记录");
    }

    /**
     * 轮询等待异步通知落库（@Async 触发）
     */
    private List<NotifyLog> awaitLogs(String tenantId, String scene, int expect) throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            List<NotifyLog> rows = org.dromara.common.tenant.helper.TenantHelper.ignore(() ->
                notifyLogMapper.selectList(new LambdaQueryWrapper<NotifyLog>()
                    .eq(NotifyLog::getTenantId, tenantId)
                    .eq(NotifyLog::getScene, scene)
                    .orderByAsc(NotifyLog::getId)));
            if (rows.size() >= expect) {
                return rows;
            }
            Thread.sleep(200);
        }
        throw new AssertionError("等待通知日志超时 tenant=" + tenantId + " scene=" + scene + " expect=" + expect);
    }

    private String login(String tenantId, String username, String password, String clientId) throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                .header("clientid", clientId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"tenantId\":\"" + tenantId + "\",\"username\":\"" + username + "\",\"password\":\""
                    + password + "\",\"clientId\":\"" + clientId + "\",\"grantType\":\"password\"}")
                    .getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = readJson(result);
        assertEquals(200, root.get("code").asInt(), "登录失败(" + tenantId + "/" + username + ")：" + root);
        return root.at("/data/access_token").asText();
    }

    private String storeLogin() throws Exception {
        MvcResult result = mockMvc.perform(post("/store-api/auth/login")
                .header("clientid", STORE_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identity\":\"store\",\"code\":\"S001\",\"password\":\"123456\"}"
                    .getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = readJson(result);
        assertEquals(200, root.get("code").asInt(), "门店登录失败：" + root);
        return root.at("/data/access_token").asText();
    }

    private JsonNode call(String token, String method, String url, String body) throws Exception {
        var request = switch (method) {
            case "POST" -> post(url);
            case "PUT" -> put(url);
            default -> get(url);
        };
        request.headers(auth(token, ADMIN_CLIENT_ID));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body.getBytes(StandardCharsets.UTF_8));
        }
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        return readJson(result);
    }

    private JsonNode callStore(String token, String body) throws Exception {
        MvcResult result = mockMvc.perform(post("/store-api/sale/submit")
                .headers(auth(token, STORE_CLIENT_ID))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        return readJson(result);
    }

    private HttpHeaders auth(String token, String clientId) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("clientid", clientId);
        headers.add("Authorization", "Bearer " + token);
        return headers;
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
