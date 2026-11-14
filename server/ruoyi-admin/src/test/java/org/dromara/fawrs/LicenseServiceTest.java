package org.dromara.fawrs;

import org.dromara.fawrs.license.LicenseInfo;
import org.dromara.fawrs.license.LicenseProperties;
import org.dromara.fawrs.license.LicenseService;
import org.dromara.fawrs.license.LicenseStatus;
import org.dromara.fawrs.license.MachineFingerprint;
import org.dromara.fawrs.license.mapper.LicenseTenantMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * M6 授权许可单测：评估六用例 + 签发/验签/篡改（Java 端签名，license-gen.sh 的 openssl 签名在演练中互验）
 */
@Tag("dev")
class LicenseServiceTest {

    private LicenseService service;

    @BeforeEach
    void setUp() {
        LicenseProperties props = new LicenseProperties();
        LicenseTenantMapper counter = () -> 0;
        service = new LicenseService(props, counter);
    }

    private LicenseInfo lic(List<String> machines, LocalDate expires, int limit) {
        LicenseInfo info = new LicenseInfo();
        info.setIssuer("test");
        info.setMachineCodes(machines);
        info.setExpiresAt(expires);
        info.setTenantLimit(limit);
        return info;
    }

    @Test
    @DisplayName("评估：浮动许可（不绑机）+ 未到期 + 不限数量 → VALID")
    void floatingValid() {
        assertEquals(LicenseStatus.VALID,
            service.evaluate(lic(List.of(), LocalDate.now().plusDays(30), -1), List.of("x"), 99, LocalDate.now()));
    }

    @Test
    @DisplayName("评估：绑机但当前机指纹不在列表 → MACHINE_MISMATCH")
    void machineMismatch() {
        assertEquals(LicenseStatus.MACHINE_MISMATCH,
            service.evaluate(lic(List.of("aaa"), LocalDate.now().plusDays(30), -1), List.of("bbb"), 0, LocalDate.now()));
    }

    @Test
    @DisplayName("评估：绑机且任一候选命中 → VALID")
    void machineHit() {
        assertEquals(LicenseStatus.VALID,
            service.evaluate(lic(List.of("aaa", "bbb"), LocalDate.now().plusDays(30), -1), List.of("ccc", "bbb"), 0, LocalDate.now()));
    }

    @Test
    @DisplayName("评估：已过期 → EXPIRED")
    void expired() {
        assertEquals(LicenseStatus.EXPIRED,
            service.evaluate(lic(List.of(), LocalDate.now().minusDays(1), -1), List.of(), 0, LocalDate.now()));
    }

    @Test
    @DisplayName("评估：超出批发商数上限 → OVER_LIMIT；等于上限 → VALID")
    void overLimit() {
        LicenseInfo info = lic(List.of(), LocalDate.now().plusDays(30), 2);
        assertEquals(LicenseStatus.OVER_LIMIT, service.evaluate(info, List.of(), 3, LocalDate.now()));
        assertEquals(LicenseStatus.VALID, service.evaluate(info, List.of(), 2, LocalDate.now()));
    }

    @Test
    @DisplayName("签发/验签/篡改/缺文件：refresh 全状态")
    void signVerifyTamper() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();

        LicenseProperties props = new LicenseProperties();
        props.setEnabled(true);
        props.setPublicKey(Base64.getEncoder().encodeToString(kp.getPublic().getEncoded()));
        Path licFile = Files.createTempFile("license-test", ".lic");
        props.setFile(licFile.toString());
        LicenseService realService = new LicenseService(props, () -> 0);

        // 未启用 → DISABLED 且不只读
        LicenseProperties disabledProps = new LicenseProperties();
        LicenseService disabled = new LicenseService(disabledProps, () -> 0);
        disabled.refresh();
        assertFalse(disabled.isReadonly());

        // 缺文件 → MISSING_FILE
        Files.delete(licFile);
        assertEquals(LicenseStatus.MISSING_FILE, realService.refresh());
        assertTrue(realService.isReadonly());

        // 签发有效许可 → VALID
        String payload = "{\"issuer\":\"boxiang\",\"machineCodes\":[],\"expiresAt\":\""
            + LocalDate.now().plusDays(30) + "\",\"tenantLimit\":-1,\"issuedAt\":\"2026-10-02\",\"note\":\"\"}";
        Files.writeString(licFile, sign(payload, kp.getPrivate()));
        assertEquals(LicenseStatus.VALID, realService.refresh());
        assertFalse(realService.isReadonly());
        assertEquals("boxiang", realService.getInfo().getIssuer());

        // 篡改 payload 一个字节（换 issuer，签名不变）→ INVALID_SIGNATURE
        String tamperedPayload = payload.replace("boxiang", "hackerX");
        String goodSig = sign(payload, kp.getPrivate());
        String tampered = Base64.getUrlEncoder().withoutPadding().encodeToString(tamperedPayload.getBytes())
            + goodSig.substring(goodSig.indexOf('.'));
        Files.writeString(licFile, tampered);
        assertEquals(LicenseStatus.INVALID_SIGNATURE, realService.refresh());
        assertTrue(realService.isReadonly());

        // 过期许可 → EXPIRED
        String expiredPayload = payload.replace(LocalDate.now().plusDays(30).toString(), LocalDate.now().minusDays(1).toString());
        Files.writeString(licFile, sign(expiredPayload, kp.getPrivate()));
        assertEquals(LicenseStatus.EXPIRED, realService.refresh());

        Files.deleteIfExists(licFile);
    }

    @Test
    @DisplayName("机器指纹候选：本机至少产出一个 sha256 hex")
    void fingerprintCandidates() {
        List<String> candidates = MachineFingerprint.candidates();
        assertFalse(candidates.isEmpty());
        assertTrue(candidates.get(0).matches("[0-9a-f]{64}"));
    }

    private String sign(String payload, PrivateKey privateKey) throws Exception {
        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(privateKey);
        signer.update(payload.getBytes());
        String jb64 = Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes());
        String sb64 = Base64.getUrlEncoder().withoutPadding().encodeToString(signer.sign());
        return jb64 + "." + sb64;
    }
}
