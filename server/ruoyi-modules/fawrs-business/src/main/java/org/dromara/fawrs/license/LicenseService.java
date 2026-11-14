package org.dromara.fawrs.license;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.fawrs.license.mapper.LicenseTenantMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Collections;
import java.util.List;

/**
 * 授权许可服务：加载/验签/评估许可状态，运行期定时复检。
 * 许可文件格式：base64url(payloadJson) + "." + base64url(RSA-SHA256 签名)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LicenseService {

    private final LicenseProperties properties;
    private final LicenseTenantMapper tenantMapper;
    private final ObjectMapper objectMapper = new ObjectMapper()
        .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule());

    private volatile LicenseStatus status = LicenseStatus.DISABLED;
    private volatile LicenseInfo info;

    /**
     * 当前是否处于只读降级（启用且状态非有效）：写接口将被拦截
     */
    public boolean isReadonly() {
        return properties.isEnabled() && status != LicenseStatus.DISABLED && status != LicenseStatus.VALID;
    }

    public LicenseStatus getStatus() {
        return properties.isEnabled() ? status : LicenseStatus.DISABLED;
    }

    public LicenseInfo getInfo() {
        return info;
    }

    /**
     * 重新加载并评估许可（启动时与定时复检调用；测试可手动触发）
     */
    public synchronized LicenseStatus refresh() {
        if (!properties.isEnabled()) {
            status = LicenseStatus.DISABLED;
            info = null;
            return status;
        }
        try {
            String content = Files.readString(Path.of(properties.getFile())).trim();
            LicenseInfo parsed = parseAndVerify(content);
            info = parsed;
            status = evaluate(parsed, MachineFingerprint.candidates(), countWholesalers(), LocalDate.now());
        } catch (java.nio.file.NoSuchFileException e) {
            info = null;
            status = LicenseStatus.MISSING_FILE;
        } catch (InvalidLicenseException e) {
            info = null;
            status = e.getStatus();
        } catch (Exception e) {
            info = null;
            status = LicenseStatus.INVALID_FORMAT;
            log.warn("[LICENSE] 许可文件读取失败: {}", e.getMessage());
        }
        if (status != LicenseStatus.VALID) {
            log.warn("[LICENSE] 许可状态: {}（系统进入只读，写接口将被拦截）", status);
        } else {
            log.info("[LICENSE] 许可有效: issuer={} expiresAt={} tenantLimit={}",
                info.getIssuer(), info.getExpiresAt(), info.getTenantLimit());
        }
        return status;
    }

    @Scheduled(fixedDelayString = "${fawrs.license.recheck-seconds:300}000", initialDelayString = "${fawrs.license.recheck-seconds:300}000")
    public void scheduledRecheck() {
        if (properties.isEnabled()) {
            refresh();
        }
    }

    /**
     * 纯评估逻辑（可单测）：指纹/到期/数量上限
     */
    public LicenseStatus evaluate(LicenseInfo license, List<String> currentMachines, int wholesalerCount, LocalDate today) {
        if (license.getMachineCodes() != null && !license.getMachineCodes().isEmpty()
            && Collections.disjoint(license.getMachineCodes(), currentMachines)) {
            return LicenseStatus.MACHINE_MISMATCH;
        }
        if (license.getExpiresAt() == null) {
            return LicenseStatus.INVALID_FORMAT;
        }
        if (today.isAfter(license.getExpiresAt())) {
            return LicenseStatus.EXPIRED;
        }
        if (license.getTenantLimit() >= 0 && wholesalerCount > license.getTenantLimit()) {
            return LicenseStatus.OVER_LIMIT;
        }
        return LicenseStatus.VALID;
    }

    private LicenseInfo parseAndVerify(String content) throws Exception {
        int dot = content.indexOf('.');
        if (dot <= 0 || dot == content.length() - 1) {
            throw new InvalidLicenseException(LicenseStatus.INVALID_FORMAT);
        }
        byte[] payloadBytes = Base64.getUrlDecoder().decode(content.substring(0, dot));
        byte[] signatureBytes = Base64.getUrlDecoder().decode(content.substring(dot + 1));
        if (!verifySignature(payloadBytes, signatureBytes)) {
            throw new InvalidLicenseException(LicenseStatus.INVALID_SIGNATURE);
        }
        LicenseInfo parsed = objectMapper.readValue(payloadBytes, LicenseInfo.class);
        if (parsed.getExpiresAt() == null) {
            throw new InvalidLicenseException(LicenseStatus.INVALID_FORMAT);
        }
        return parsed;
    }

    private boolean verifySignature(byte[] payload, byte[] signature) throws Exception {
        byte[] keyBytes = Base64.getDecoder().decode(properties.getPublicKey());
        PublicKey publicKey = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(keyBytes));
        Signature verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(publicKey);
        verifier.update(payload);
        return verifier.verify(signature);
    }

    private int countWholesalers() {
        return org.dromara.common.tenant.helper.TenantHelper.ignore(() -> tenantMapper.countWholesalers());
    }

    public static class InvalidLicenseException extends Exception {
        private final LicenseStatus status;

        public InvalidLicenseException(LicenseStatus status) {
            super(status.name());
            this.status = status;
        }

        public LicenseStatus getStatus() {
            return status;
        }
    }
}
