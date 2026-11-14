package org.dromara.fawrs.wechatopen.service;

import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.symmetric.AES;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * 授权方令牌 AES 加解密（密钥取 fawrs.integration.mp.wechat.componentAesKey，缺省 dev key；不落明文）
 */
@Component
@RequiredArgsConstructor
public class WechatOpenCrypto {

    private static final String DEFAULT_KEY = "fawrs-wxop-devkey";

    private final IntegrationProperties integrationProperties;

    public String encrypt(String plain) {
        if (StringUtils.isBlank(plain)) {
            return null;
        }
        return Base64.getEncoder().encodeToString(aes().encrypt(plain.getBytes(StandardCharsets.UTF_8)));
    }

    public String decrypt(String cipherBase64) {
        if (StringUtils.isBlank(cipherBase64)) {
            return null;
        }
        return new String(aes().decrypt(Base64.getDecoder().decode(cipherBase64)), StandardCharsets.UTF_8);
    }

    /**
     * 脱敏展示（前4后4）
     */
    public String mask(String cipherBase64) {
        String plain = decrypt(cipherBase64);
        if (StringUtils.isBlank(plain) || plain.length() <= 8) {
            return "****";
        }
        return plain.substring(0, 4) + "****" + plain.substring(plain.length() - 4);
    }

    private AES aes() {
        String key = integrationProperties.getMp().getWechat().getComponentAesKey();
        if (StringUtils.isBlank(key)) {
            key = DEFAULT_KEY;
        }
        // hutool AES 要求 16/24/32 字节密钥
        byte[] bytes = key.getBytes(StandardCharsets.UTF_8);
        byte[] normalized = new byte[16];
        System.arraycopy(bytes, 0, normalized, 0, Math.min(bytes.length, 16));
        return SecureUtil.aes(normalized);
    }
}
