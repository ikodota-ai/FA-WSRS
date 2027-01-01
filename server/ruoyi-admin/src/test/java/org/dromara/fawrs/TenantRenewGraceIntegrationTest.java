package org.dromara.fawrs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.common.core.constant.CacheNames;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-sale-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-sale-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class TenantRenewGraceIntegrationTest {

    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String STORE_CLIENT_ID = "fawrsapp";
    private static final String TENANT = "100001";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private CacheManager cacheManager;

    @AfterEach
    void evictTenantCache() {
        Cache cache = cacheManager.getCache(CacheNames.SYS_TENANT);
        if (cache != null) {
            cache.evict(TENANT);
            cache.evict("100002");
        }
    }

    private HttpHeaders headers(String clientId, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("clientid", clientId);
        if (token != null) {
            headers.add("Authorization", "Bearer " + token);
        }
        return headers;
    }

    private JsonNode loginAdminRaw() throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                .headers(headers(ADMIN_CLIENT_ID, null))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"tenantId\":\"" + TENANT + "\",\"username\":\"csa\",\"password\":\"123456\","
                    + "\"clientId\":\"" + ADMIN_CLIENT_ID + "\",\"grantType\":\"password\"}"))
            .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private JsonNode loginStoreRaw() throws Exception {
        MvcResult result = mockMvc.perform(post("/store-api/auth/login")
                .headers(headers(STORE_CLIENT_ID, null))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identity\":\"store\",\"code\":\"S001\",\"password\":\"123456\"}"))
            .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private JsonNode getJson(String token, String path) throws Exception {
        MvcResult result = mockMvc.perform(get(path).headers(headers(ADMIN_CLIENT_ID, token)))
            .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private JsonNode getStoreJson(String token, String path) throws Exception {
        MvcResult result = mockMvc.perform(get(path).headers(headers(STORE_CLIENT_ID, token)))
            .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private void expireDaysAgo(int days) {
        jdbcTemplate.update("update sys_tenant set status='0', expire_time=date_sub(now(), interval ? day) where tenant_id=?",
            days, TENANT);
        evictTenantCache();
    }

    @Test
    @DisplayName("宽限期内后台可登录续费，业务接口被拒；门店登录立即拦截")
    void graceOnlyAllowsRenewalApisAndBlocksStoreLogin() throws Exception {
        expireDaysAgo(1);

        JsonNode login = loginAdminRaw();
        assertEquals(200, login.at("/code").asInt(), "宽限期应允许后台登录：" + login);
        String token = login.at("/data/access_token").asText();

        JsonNode current = getJson(token, "/fawrs/subscription/current");
        assertEquals(200, current.at("/code").asInt(), "订阅状态应可访问：" + current);
        JsonNode plans = getJson(token, "/fawrs/subscription/plans");
        assertEquals(200, plans.at("/code").asInt(), "续费价格应可访问：" + plans);
        JsonNode payConfig = getJson(token, "/fawrs/subscription/pay-config");
        assertTrue(payConfig.at("/data/graceDays").asInt() >= 0, "应返回服务端宽限天数：" + payConfig);

        JsonNode business = getJson(token, "/fawrs/product/list");
        assertNotEquals(200, business.at("/code").asInt(), "商品业务应被到期守卫拦截：" + business);
        assertTrue(business.at("/msg").asText().contains("续费"), "应提示续费：" + business);

        JsonNode storeLogin = loginStoreRaw();
        assertNotEquals(200, storeLogin.at("/code").asInt(), "门店端不享受宽限：" + storeLogin);
        assertTrue(storeLogin.at("/msg").asText().contains("到期"), "门店应提示到期：" + storeLogin);
    }

    @Test
    @DisplayName("超过宽限期后后台禁止登录")
    void beyondGraceAdminCannotLogin() throws Exception {
        expireDaysAgo(8);

        JsonNode login = loginAdminRaw();
        assertNotEquals(200, login.at("/code").asInt(), "超过宽限期应禁止登录：" + login);
    }

    @Test
    @DisplayName("企业到期后，门店旧 Token 也立即停止访问")
    void existingStoreTokenStopsWorkingImmediatelyAfterExpiry() throws Exception {
        JsonNode login = loginStoreRaw();
        String token = login.at("/data/access_token").asText();
        JsonNode beforeExpiry = getStoreJson(token, "/store-api/sale/page?pageNum=1&pageSize=1");
        assertEquals(200, beforeExpiry.at("/code").asInt(), "到期前旧 Token 应可访问：" + beforeExpiry);

        expireDaysAgo(1);

        JsonNode afterExpiry = getStoreJson(token, "/store-api/sale/page?pageNum=1&pageSize=1");
        assertNotEquals(200, afterExpiry.at("/code").asInt(), "旧 Token 不应获得宽限期：" + afterExpiry);
        assertTrue(afterExpiry.at("/msg").asText().contains("到期"), "应提示服务到期：" + afterExpiry);
    }
}
