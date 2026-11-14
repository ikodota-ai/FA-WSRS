package org.dromara.fawrs.qrcode.service;

import cn.hutool.crypto.digest.HMac;
import cn.hutool.crypto.digest.HmacAlgorithm;
import lombok.RequiredArgsConstructor;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;

/**
 * 活码防伪签名（PRD 18.5：sign = HMAC-SHA256(c + activityId, 企业级密钥) 取前 16 hex）
 * 伪造 URL 必不过；密钥由 QrcodeSecretService 按企业管理（可轮换）
 */
@Service
@RequiredArgsConstructor
public class QrcodeSignService {

    private static final int SIGN_LEN = 16;

    private final QrcodeSecretService secretService;
    private final IntegrationProperties integrationProperties;

    /**
     * 计算防伪签名（前 16 位 hex）
     */
    public String sign(String tenantId, String uniqueValue, Long activityId) {
        String secret = secretService.ensureSecret(tenantId);
        HMac hmac = new HMac(HmacAlgorithm.HmacSHA256, secret.getBytes(StandardCharsets.UTF_8));
        return hmac.digestHex(uniqueValue + activityId).substring(0, SIGN_LEN);
    }

    /**
     * 校验防伪签名（常量时间比较防时序侧信道）
     */
    public boolean verify(String tenantId, String uniqueValue, Long activityId, String sign) {
        if (sign == null || sign.length() != SIGN_LEN) {
            return false;
        }
        return constantTimeEquals(sign(tenantId, uniqueValue, activityId), sign);
    }

    /**
     * QR 内容：{claimBaseUrl}?c={唯一值}&s={sign}
     */
    public String qrContent(String tenantId, String uniqueValue, Long activityId) {
        return integrationProperties.getQrcode().getClaimBaseUrl()
            + "?c=" + uniqueValue + "&s=" + sign(tenantId, uniqueValue, activityId);
    }

    private boolean constantTimeEquals(String a, String b) {
        if (a.length() != b.length()) {
            return false;
        }
        int diff = 0;
        for (int i = 0; i < a.length(); i++) {
            diff |= a.charAt(i) ^ b.charAt(i);
        }
        return diff == 0;
    }
}
