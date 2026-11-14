package org.dromara.fawrs.qrcode.service;

import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.symmetric.AES;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.mapper.TenantWeworkConfigMapper;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/**
 * 租户级微信凭证管理（PRD §18.9，仿 ErpConfigService：AES 加密存储不落明文，接口脱敏不回传密钥）
 * provider=mock 留空即 Mock 降级；provider=wework 需 corpid/secret/商户号/APIv3 密钥齐全（缺一视为未就绪降级 Mock）
 */
@Service
@RequiredArgsConstructor
public class TenantWeworkConfigService {

    private final TenantWeworkConfigMapper configMapper;
    private final IntegrationProperties integrationProperties;

    /**
     * 查询租户配置（跨上下文安全：显式 tenant_id + ignore；匿名/异步/平台上下文可用）
     */
    public TenantWeworkConfig getByTenant(String tenantId) {
        return TenantHelper.ignore(() -> configMapper.selectOne(new LambdaQueryWrapper<TenantWeworkConfig>()
            .eq(TenantWeworkConfig::getTenantId, tenantId)));
    }

    /**
     * 管理端视图（脱敏：密钥不回传，只回 hasXxx 布尔）
     */
    public Map<String, Object> maskedView(String tenantId) {
        TenantWeworkConfig config = getByTenant(tenantId);
        Map<String, Object> view = new HashMap<>();
        view.put("provider", config == null ? TenantWeworkConfig.PROVIDER_MOCK : config.getProvider());
        view.put("corpId", config == null ? null : config.getCorpId());
        view.put("mchId", config == null ? null : config.getMchId());
        view.put("contactConfigId", config == null ? null : config.getContactConfigId());
        view.put("contactQrUrl", config == null ? null : config.getContactQrUrl());
        view.put("remark", config == null ? null : config.getRemark());
        view.put("agentId", config == null ? null : config.getAgentId());
        view.put("callbackToken", config == null ? null : config.getCallbackToken());
        view.put("hasCorpSecret", config != null && StringUtils.isNotBlank(config.getCorpSecretEnc()));
        view.put("hasApiV3Key", config != null && StringUtils.isNotBlank(config.getApiV3KeyEnc()));
        view.put("hasCallbackAesKey", config != null && StringUtils.isNotBlank(config.getCallbackAesKeyEnc()));
        view.put("ready", ready(config));
        view.put("msgReady", msgReady(config));
        return view;
    }

    /**
     * 保存（upsert）：corpSecret/apiV3Key 传空表示保持不变；provider=wework 校验必填（已有密钥视同已填）
     */
    public void save(String tenantId, String provider, String corpId, String corpSecret, String mchId,
                     String apiV3Key, String contactConfigId, String contactQrUrl, String remark,
                     String agentId, String callbackToken, String callbackAesKey) {
        if (!TenantWeworkConfig.PROVIDER_MOCK.equals(provider) && !TenantWeworkConfig.PROVIDER_WEWORK.equals(provider)) {
            throw new ServiceException("不支持的发放通道：" + provider + "（可选 mock/wework）");
        }
        TenantWeworkConfig config = getByTenant(tenantId);
        boolean insert = config == null;
        if (insert) {
            config = new TenantWeworkConfig();
            config.setTenantId(tenantId);
            config.setCreateTime(LocalDateTime.now());
        }
        if (TenantWeworkConfig.PROVIDER_WEWORK.equals(provider)) {
            boolean secretOk = StringUtils.isNotBlank(corpSecret) || StringUtils.isNotBlank(config.getCorpSecretEnc());
            boolean keyOk = StringUtils.isNotBlank(apiV3Key) || StringUtils.isNotBlank(config.getApiV3KeyEnc());
            if (StringUtils.isBlank(corpId) || !secretOk || StringUtils.isBlank(mchId) || !keyOk) {
                throw new ServiceException("企业微信通道必须填写 corpid、应用 secret、企业支付商户号与 APIv3 密钥");
            }
        }
        config.setProvider(provider);
        config.setCorpId(StringUtils.trimToNull(corpId));
        config.setMchId(StringUtils.trimToNull(mchId));
        config.setContactConfigId(StringUtils.trimToNull(contactConfigId));
        config.setContactQrUrl(StringUtils.trimToNull(contactQrUrl));
        config.setAgentId(StringUtils.trimToNull(agentId));
        config.setCallbackToken(StringUtils.trimToNull(callbackToken));
        config.setRemark(remark);
        if (StringUtils.isNotBlank(callbackAesKey)) {
            String trimmedAesKey = callbackAesKey.trim();
            if (trimmedAesKey.length() != 43) {
                throw new ServiceException("回调 EncodingAESKey 必须为 43 位字符（企微管理后台回调配置页生成）");
            }
            config.setCallbackAesKeyEnc(encrypt(trimmedAesKey));
        }
        if (StringUtils.isNotBlank(corpSecret)) {
            config.setCorpSecretEnc(encrypt(corpSecret.trim()));
        }
        if (StringUtils.isNotBlank(apiV3Key)) {
            config.setApiV3KeyEnc(encrypt(apiV3Key.trim()));
        }
        config.setUpdateTime(LocalDateTime.now());
        if (insert) {
            configMapper.insert(config);
        } else {
            configMapper.updateById(config);
        }
    }

    /**
     * 通道是否就绪（wework 且四要素齐全）
     */
    public boolean ready(TenantWeworkConfig config) {
        return config != null && TenantWeworkConfig.PROVIDER_WEWORK.equals(config.getProvider())
            && StringUtils.isNotBlank(config.getCorpId()) && StringUtils.isNotBlank(config.getCorpSecretEnc())
            && StringUtils.isNotBlank(config.getMchId()) && StringUtils.isNotBlank(config.getApiV3KeyEnc());
    }

    /**
     * 解密企微应用 secret（就绪时调用）
     */
    public String corpSecretOf(TenantWeworkConfig config) {
        return decrypt(config.getCorpSecretEnc());
    }

    /**
     * 解密 APIv3 密钥（就绪时调用）
     */
    public String apiV3KeyOf(TenantWeworkConfig config) {
        return decrypt(config.getApiV3KeyEnc());
    }

    /**
     * 消息链路就绪（回调/欢迎语/OAuth 五要素：corpid+secret+agentid+回调Token+回调AESKey）
     */
    public boolean msgReady(TenantWeworkConfig config) {
        return config != null && TenantWeworkConfig.PROVIDER_WEWORK.equals(config.getProvider())
            && StringUtils.isNotBlank(config.getCorpId()) && StringUtils.isNotBlank(config.getCorpSecretEnc())
            && StringUtils.isNotBlank(config.getAgentId()) && StringUtils.isNotBlank(config.getCallbackToken())
            && StringUtils.isNotBlank(config.getCallbackAesKeyEnc());
    }

    /**
     * 解密回调 EncodingAESKey（回调验签解密用）
     */
    public String callbackAesKeyOf(TenantWeworkConfig config) {
        return decrypt(config.getCallbackAesKeyEnc());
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
