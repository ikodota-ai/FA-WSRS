package org.dromara.fawrs.erp.service;

import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.symmetric.AES;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.erp.domain.TenantErpConfig;
import org.dromara.fawrs.erp.mapper.TenantErpConfigMapper;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Base64;

/**
 * 租户 ERP 配置管理（app_secret AES 加密存储，不落明文；接口返回脱敏）
 */
@Service
@RequiredArgsConstructor
public class ErpConfigService {

    private final TenantErpConfigMapper erpConfigMapper;
    private final IntegrationProperties integrationProperties;

    /** 适配器类型 → 显示名（demo 无需凭证；其余走租户配置凭证） */
    private static final java.util.Map<String, String> TYPES = java.util.Map.of(
        "demo", "Demo 演示厂商",
        "http", "通用 HTTP JSON 适配器",
        "gjp", "管家婆适配器",
        "yonyou", "用友适配器",
        "kingdee", "金蝶适配器");

    /**
     * 查询租户配置（跨上下文安全：显式 tenant_id + ignore）
     */
    public TenantErpConfig getByTenant(String tenantId) {
        return TenantHelper.ignore(() ->
            erpConfigMapper.selectOne(new LambdaQueryWrapper<TenantErpConfig>()
                .eq(TenantErpConfig::getTenantId, tenantId)));
    }

    /**
     * 保存（upsert）：appSecret 传空表示保持不变；http/gjp/yonyou/kingdee 类型校验必填项
     */
    public TenantErpConfig save(String tenantId, String erpType, String baseUrl, String appKey,
                                String appSecret, String status, String remark) {
        if (!TYPES.containsKey(erpType)) {
            throw new ServiceException("不支持的适配器类型：" + erpType + "（可选 demo/http/gjp/yonyou/kingdee）");
        }
        if (!"demo".equals(erpType)) {
            if (baseUrl == null || baseUrl.isBlank()) {
                throw new ServiceException(TYPES.get(erpType) + "必须填写 ERP 服务地址");
            }
            TenantErpConfig existProbe = getByTenant(tenantId);
            boolean secretKept = (appSecret == null || appSecret.isBlank())
                && existProbe != null && existProbe.getAppSecretEnc() != null && !existProbe.getAppSecretEnc().isBlank();
            if ((appKey == null || appKey.isBlank()) || !secretKept && (appSecret == null || appSecret.isBlank())) {
                throw new ServiceException(TYPES.get(erpType) + "必须填写 AppKey 与 AppSecret");
            }
        }
        TenantErpConfig config = getByTenant(tenantId);
        boolean insert = config == null;
        if (insert) {
            config = new TenantErpConfig();
            config.setTenantId(tenantId);
            config.setCreateTime(LocalDateTime.now());
        }
        config.setErpType(erpType);
        config.setBaseUrl(baseUrl == null ? "" : baseUrl.trim());
        config.setAppKey(appKey == null ? "" : appKey.trim());
        if (appSecret != null && !appSecret.isBlank()) {
            config.setAppSecretEnc(encrypt(appSecret.trim()));
        }
        config.setStatus("0".equals(status) ? "0" : "1");
        config.setRemark(remark);
        config.setUpdateTime(LocalDateTime.now());
        if (insert) {
            erpConfigMapper.insert(config);
        } else {
            erpConfigMapper.updateById(config);
        }
        return config;
    }

    public void markTested(Long configId) {
        TenantErpConfig config = new TenantErpConfig();
        config.setId(configId);
        config.setLastTestTime(LocalDateTime.now());
        erpConfigMapper.updateById(config);
    }

    /**
     * 解密 AppSecret（仅网关内部使用）
     */
    public String decryptSecret(TenantErpConfig config) {
        if (config.getAppSecretEnc() == null || config.getAppSecretEnc().isBlank()) {
            return "";
        }
        byte[] plain = aes().decrypt(Base64.getDecoder().decode(config.getAppSecretEnc()));
        return new String(plain, StandardCharsets.UTF_8);
    }

    private String encrypt(String plain) {
        return Base64.getEncoder().encodeToString(aes().encrypt(plain.getBytes(StandardCharsets.UTF_8)));
    }

    private AES aes() {
        String key = integrationProperties.getErp().getSecretKey();
        return SecureUtil.aes(key.getBytes(StandardCharsets.UTF_8));
    }
}
