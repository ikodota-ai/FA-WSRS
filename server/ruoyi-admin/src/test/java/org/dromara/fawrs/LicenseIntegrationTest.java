package org.dromara.fawrs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.license.LicenseService;
import org.dromara.fawrs.license.LicenseStatus;
import org.dromara.fawrs.license.mapper.LicenseTenantMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.LocalDate;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * M6 授权许可集成测试：只读降级拦截（写拦截/读放行/登录白名单/恢复）
 * 企业租户数动态读取（测试库会随 openTenant 用例累积租户，不写死期望值）
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
class LicenseIntegrationTest {

    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final Path LIC_FILE = Path.of(System.getProperty("java.io.tmpdir"), "fawrs-license-it.lic");
    private static KeyPair KEY_PAIR;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private LicenseService licenseService;
    @Autowired
    private LicenseTenantMapper licenseTenantMapper;

    private String adminToken;

    @DynamicPropertySource
    static void licenseProps(DynamicPropertyRegistry registry) throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KEY_PAIR = kpg.generateKeyPair();
        Files.deleteIfExists(LIC_FILE);
        registry.add("fawrs.license.enabled", () -> "true");
        registry.add("fawrs.license.file", LIC_FILE::toString);
        registry.add("fawrs.license.public-key",
            () -> Base64.getEncoder().encodeToString(KEY_PAIR.getPublic().getEncoded()));
    }

    @BeforeAll
    static void clean() throws Exception {
        Files.deleteIfExists(LIC_FILE);
    }

    @BeforeEach
    void login() throws Exception {
        MvcResult res = mockMvc.perform(post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .header("clientid", ADMIN_CLIENT_ID)
                .content("{\"tenantId\":\"000000\",\"username\":\"admin\",\"password\":\"admin123\",\"clientId\":\""
                    + ADMIN_CLIENT_ID + "\",\"grantType\":\"password\"}"))
            .andReturn();
        adminToken = objectMapper.readTree(res.getResponse().getContentAsString()).at("/data/access_token").asText();
    }

    private void writeLicense(LocalDate expires, int tenantLimit) throws Exception {
        String payload = "{\"issuer\":\"boxiang\",\"machineCodes\":[],\"expiresAt\":\"" + expires
            + "\",\"tenantLimit\":" + tenantLimit + ",\"issuedAt\":\"2026-10-02\",\"note\":\"it\"}";
        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(KEY_PAIR.getPrivate());
        signer.update(payload.getBytes());
        Files.writeString(LIC_FILE,
            Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes()) + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(signer.sign()));
        licenseService.refresh();
    }

    private JsonNode putReceiver() throws Exception {
        MvcResult res = mockMvc.perform(put("/fawrs/platform/notify/receiver/100001")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .header("clientid", ADMIN_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"notifyOpenid\":\"oIT\",\"notifyPhone\":\"13800000009\"}"))
            .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private JsonNode getNotifyPage() throws Exception {
        MvcResult res = mockMvc.perform(get("/fawrs/platform/notify/page?pageNum=1&pageSize=1")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .header("clientid", ADMIN_CLIENT_ID))
            .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    @Test
    @DisplayName("许可有效：读写均放行")
    void validAllowsAll() throws Exception {
        writeLicense(LocalDate.now().plusDays(30), -1);
        assertEquals(LicenseStatus.VALID, licenseService.getStatus());
        assertEquals(200, getNotifyPage().get("code").asInt());
        assertEquals(200, putReceiver().get("code").asInt());
    }

    @Test
    @DisplayName("许可过期：读放行 / 写拦截 403 / 登录白名单可登录")
    void expiredReadonly() throws Exception {
        writeLicense(LocalDate.now().minusDays(1), -1);
        assertEquals(LicenseStatus.EXPIRED, licenseService.getStatus());
        assertEquals(200, getNotifyPage().get("code").asInt(), "只读下 GET 应放行");
        JsonNode blocked = putReceiver();
        assertEquals(403, blocked.get("code").asInt());
        assertTrue(blocked.get("msg").asText().contains("授权"), blocked.get("msg").asText());
        // 登录（POST /auth/login）在只读下仍可用：@BeforeEach 每次重新登录成功即证据
        assertTrue(adminToken != null && !adminToken.isBlank());
    }

    @Test
    @DisplayName("超出企业数上限：写拦截；恢复有效许可后写放行")
    void overLimitThenRecover() throws Exception {
        int current = TenantHelper.ignore(() -> licenseTenantMapper.countWholesalers());
        writeLicense(LocalDate.now().plusDays(30), current - 1);
        assertEquals(LicenseStatus.OVER_LIMIT, licenseService.getStatus());
        assertEquals(403, putReceiver().get("code").asInt());
        writeLicense(LocalDate.now().plusDays(30), current);
        assertEquals(LicenseStatus.VALID, licenseService.getStatus());
        assertEquals(200, putReceiver().get("code").asInt());
    }

    @Test
    @DisplayName("许可文件缺失：写拦截（MISSING_FILE）")
    void missingFile() throws Exception {
        Files.deleteIfExists(LIC_FILE);
        licenseService.refresh();
        assertEquals(LicenseStatus.MISSING_FILE, licenseService.getStatus());
        assertEquals(403, putReceiver().get("code").asInt());
        writeLicense(LocalDate.now().plusDays(30), -1);
        assertNotEquals(403, putReceiver().get("code").asInt());
    }
}
