package org.dromara.fawrs.qrcode.service;

import cn.hutool.core.util.RandomUtil;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.symmetric.AES;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.qrcode.domain.QrcodeSecret;
import org.dromara.fawrs.qrcode.mapper.QrcodeSecretMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Base64;

/**
 * 企业活码 HMAC 密钥管理（PRD 18.5：sign=HMAC-SHA256(c+activityId, 企业级密钥)，平台生成可轮换）
 * 密钥 AES 加密存储不落明文；ensure 幂等（uk(tenant_id) 兜底并发）
 */
@Service
@RequiredArgsConstructor
public class QrcodeSecretService {

    private final QrcodeSecretMapper secretMapper;
    private final IntegrationProperties integrationProperties;

    /**
     * 确保企业密钥存在（无则生成），返回明文密钥
     */
    public String ensureSecret(String tenantId) {
        QrcodeSecret row = secretMapper.selectOne(new LambdaQueryWrapper<QrcodeSecret>()
            .eq(QrcodeSecret::getTenantId, tenantId));
        if (row != null) {
            return decrypt(row.getSecretEnc());
        }
        String plain = RandomUtil.randomString(32);
        QrcodeSecret insert = new QrcodeSecret();
        insert.setTenantId(tenantId);
        insert.setSecretEnc(encrypt(plain));
        insert.setVersion(1);
        insert.setStatus("0");
        insert.setCreateTime(LocalDateTime.now());
        try {
            secretMapper.insert(insert);
        } catch (DuplicateKeyException e) {
            // 并发 ensure：另一请求已建，重读
            QrcodeSecret hit = secretMapper.selectOne(new LambdaQueryWrapper<QrcodeSecret>()
                .eq(QrcodeSecret::getTenantId, tenantId));
            if (hit == null) {
                throw e;
            }
            return decrypt(hit.getSecretEnc());
        }
        return plain;
    }

    /**
     * 读取明文密钥（不存在返回 null，不自动创建）
     */
    public String secretOf(String tenantId) {
        QrcodeSecret row = secretMapper.selectOne(new LambdaQueryWrapper<QrcodeSecret>()
            .eq(QrcodeSecret::getTenantId, tenantId));
        return row == null ? null : decrypt(row.getSecretEnc());
    }

    /**
     * 轮换密钥（生成新密钥，version+1），返回新明文
     */
    public String rotate(String tenantId) {
        QrcodeSecret row = secretMapper.selectOne(new LambdaQueryWrapper<QrcodeSecret>()
            .eq(QrcodeSecret::getTenantId, tenantId));
        if (row == null) {
            throw new ServiceException("密钥不存在，请先初始化（ensureSecret）");
        }
        String plain = RandomUtil.randomString(32);
        QrcodeSecret update = new QrcodeSecret();
        update.setId(row.getId());
        update.setSecretEnc(encrypt(plain));
        update.setVersion(row.getVersion() + 1);
        update.setUpdateTime(LocalDateTime.now());
        secretMapper.updateById(update);
        return plain;
    }

    private String encrypt(String plain) {
        return Base64.getEncoder().encodeToString(aes().encrypt(plain.getBytes(StandardCharsets.UTF_8)));
    }

    private String decrypt(String enc) {
        return new String(aes().decrypt(Base64.getDecoder().decode(enc)), StandardCharsets.UTF_8);
    }

    private AES aes() {
        String key = integrationProperties.getQrcode().getSecretKey();
        return SecureUtil.aes(key.getBytes(StandardCharsets.UTF_8));
    }
}
