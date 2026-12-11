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
import org.dromara.fawrs.qrcode.dto.WeworkConfigBody;
import org.dromara.fawrs.qrcode.mapper.TenantWeworkConfigMapper;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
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
        view.put("contactUserids", config == null ? null : config.getContactUserids());
        view.put("remark", config == null ? null : config.getRemark());
        view.put("agentId", config == null ? null : config.getAgentId());
        view.put("payAgentId", config == null ? null : config.getPayAgentId());
        view.put("callbackToken", config == null ? null : config.getCallbackToken());
        view.put("hasCorpSecret", config != null && StringUtils.isNotBlank(config.getCorpSecretEnc()));
        view.put("hasApiV3Key", config != null && StringUtils.isNotBlank(config.getApiV3KeyEnc()));
        view.put("hasApiV2Key", config != null && StringUtils.isNotBlank(config.getApiV2KeyEnc()));
        view.put("hasPaySecret", config != null && StringUtils.isNotBlank(config.getPaySecretEnc()));
        view.put("hasPayCert", config != null && config.getPayCertEnc() != null && config.getPayCertEnc().length > 0);
        view.put("hasPayCertPassword", config != null && StringUtils.isNotBlank(config.getPayCertPasswordEnc()));
        view.put("hasCallbackAesKey", config != null && StringUtils.isNotBlank(config.getCallbackAesKeyEnc()));
        view.put("ready", ready(config));
        view.put("msgReady", msgReady(config));
        view.put("contactReady", contactReady(config));
        view.put("redpackReady", redpackReady(config));
        view.put("missingRedpackFields", missingRedpackFields(config));
        return view;
    }

    public void save(String tenantId, String provider, String corpId, String corpSecret, String mchId,
                     String apiV3Key, String contactConfigId, String contactQrUrl, String remark,
                     String agentId, String callbackToken, String callbackAesKey) {
        save(tenantId, new WeworkConfigBody(provider, corpId, corpSecret, mchId, apiV3Key,
            contactConfigId, contactQrUrl, remark, agentId, callbackToken, callbackAesKey));
    }

    /**
     * 保存（upsert）：corpSecret/apiV3Key 传空表示保持不变；provider=wework 校验必填（已有密钥视同已填）
     */
    public void save(String tenantId, WeworkConfigBody body) {
        String provider = body.provider();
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
            boolean secretOk = StringUtils.isNotBlank(body.corpSecret()) || StringUtils.isNotBlank(config.getCorpSecretEnc());
            if (StringUtils.isBlank(body.corpId()) || !secretOk || StringUtils.isBlank(body.mchId())) {
                throw new ServiceException("企业微信通道必须填写 corpid、应用 secret 与企业支付商户号");
            }
        }
        config.setProvider(provider);
        config.setCorpId(StringUtils.trimToNull(body.corpId()));
        config.setMchId(StringUtils.trimToNull(body.mchId()));
        config.setContactConfigId(StringUtils.trimToNull(body.contactConfigId()));
        config.setContactQrUrl(StringUtils.trimToNull(body.contactQrUrl()));
        config.setAgentId(StringUtils.trimToNull(body.agentId()));
        config.setCallbackToken(StringUtils.trimToNull(body.callbackToken()));
        config.setRemark(body.remark());
        if (body.contactUserids() != null) {
            config.setContactUserids(StringUtils.trimToNull(body.contactUserids()));
        }
        if (body.payAgentId() != null) {
            config.setPayAgentId(StringUtils.trimToNull(body.payAgentId()));
        }
        if (StringUtils.isNotBlank(body.callbackAesKey())) {
            String trimmedAesKey = body.callbackAesKey().trim();
            if (trimmedAesKey.length() != 43) {
                throw new ServiceException("回调 EncodingAESKey 必须为 43 位字符（企微管理后台回调配置页生成）");
            }
            config.setCallbackAesKeyEnc(encrypt(trimmedAesKey));
        }
        if (StringUtils.isNotBlank(body.corpSecret())) {
            config.setCorpSecretEnc(encrypt(body.corpSecret().trim()));
        }
        if (StringUtils.isNotBlank(body.apiV3Key())) {
            config.setApiV3KeyEnc(encrypt(body.apiV3Key().trim()));
        }
        if (StringUtils.isNotBlank(body.paySecret())) {
            config.setPaySecretEnc(encrypt(body.paySecret().trim()));
        }
        if (StringUtils.isNotBlank(body.apiV2Key())) {
            config.setApiV2KeyEnc(encrypt(body.apiV2Key().trim()));
        }
        if (StringUtils.isNotBlank(body.payCertPassword())) {
            config.setPayCertPasswordEnc(encrypt(body.payCertPassword().trim()));
        }
        config.setUpdateTime(LocalDateTime.now());
        if (insert) {
            configMapper.insert(config);
        } else {
            configMapper.updateById(config);
        }
    }

    public void uploadPayCert(String tenantId, MultipartFile file, String password) {
        if (file == null || file.isEmpty()) {
            throw new ServiceException("请选择 PKCS12 证书文件");
        }
        if (StringUtils.isBlank(password)) {
            throw new ServiceException("请输入证书密码");
        }
        try {
            KeyStore keyStore = KeyStore.getInstance("PKCS12");
            keyStore.load(new ByteArrayInputStream(file.getBytes()), password.toCharArray());
        } catch (Exception ignored) {
            throw new ServiceException("PKCS12 证书无法加载，请确认证书格式和密码");
        }
        TenantWeworkConfig config = getByTenant(tenantId);
        if (config == null) {
            throw new ServiceException("请先保存企业微信基础配置，再上传支付证书");
        }
        try {
            config.setPayCertEnc(encryptBytes(file.getBytes()));
        } catch (Exception e) {
            throw new ServiceException("证书读取失败，请重新上传");
        }
        config.setPayCertPasswordEnc(encrypt(password));
        config.setUpdateTime(LocalDateTime.now());
        configMapper.updateById(config);
    }

    /**
     * 通道是否就绪（wework 且四要素齐全）
     */
    public boolean ready(TenantWeworkConfig config) {
        return config != null && TenantWeworkConfig.PROVIDER_WEWORK.equals(config.getProvider())
            && StringUtils.isNotBlank(config.getCorpId()) && StringUtils.isNotBlank(config.getCorpSecretEnc())
            && StringUtils.isNotBlank(config.getMchId()) && StringUtils.isNotBlank(config.getApiV3KeyEnc());
    }

    public boolean contactReady(TenantWeworkConfig config) {
        return msgReady(config) && StringUtils.isNotBlank(config.getContactUserids());
    }

    public boolean redpackReady(TenantWeworkConfig config) {
        return config != null && TenantWeworkConfig.PROVIDER_WEWORK.equals(config.getProvider())
            && StringUtils.isNotBlank(config.getCorpId())
            && StringUtils.isNotBlank(config.getCorpSecretEnc())
            && StringUtils.isNotBlank(config.getPayAgentId())
            && StringUtils.isNotBlank(config.getPaySecretEnc())
            && StringUtils.isNotBlank(config.getMchId())
            && StringUtils.isNotBlank(config.getApiV2KeyEnc())
            && config.getPayCertEnc() != null && config.getPayCertEnc().length > 0
            && StringUtils.isNotBlank(config.getPayCertPasswordEnc());
    }

    public List<String> missingRedpackFields(TenantWeworkConfig config) {
        List<String> missing = new ArrayList<>();
        if (config == null || !TenantWeworkConfig.PROVIDER_WEWORK.equals(config.getProvider())) {
            missing.add("provider");
        }
        if (config == null || StringUtils.isBlank(config.getCorpId())) {
            missing.add("corpId");
        }
        if (config == null || StringUtils.isBlank(config.getCorpSecretEnc())) {
            missing.add("corpSecret");
        }
        if (config == null || StringUtils.isBlank(config.getPayAgentId())) {
            missing.add("payAgentId");
        }
        if (config == null || StringUtils.isBlank(config.getPaySecretEnc())) {
            missing.add("paySecret");
        }
        if (config == null || StringUtils.isBlank(config.getMchId())) {
            missing.add("mchId");
        }
        if (config == null || StringUtils.isBlank(config.getApiV2KeyEnc())) {
            missing.add("apiV2Key");
        }
        if (config == null || config.getPayCertEnc() == null || config.getPayCertEnc().length == 0) {
            missing.add("payCert");
        }
        if (config == null || StringUtils.isBlank(config.getPayCertPasswordEnc())) {
            missing.add("payCertPassword");
        }
        return missing;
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

    public String paySecretOf(TenantWeworkConfig config) {
        return decrypt(config.getPaySecretEnc());
    }

    public String apiV2KeyOf(TenantWeworkConfig config) {
        return decrypt(config.getApiV2KeyEnc());
    }

    public String payCertPasswordOf(TenantWeworkConfig config) {
        return decrypt(config.getPayCertPasswordEnc());
    }

    public byte[] payCertOf(TenantWeworkConfig config) {
        return decryptBytes(config.getPayCertEnc());
    }

    public String encryptOpenid(String openid) {
        return encrypt(openid);
    }

    public String decryptOpenid(String openidEnc) {
        return decrypt(openidEnc);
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

    private byte[] encryptBytes(byte[] plain) {
        return aes().encrypt(plain);
    }

    private String decrypt(String enc) {
        return new String(aes().decrypt(Base64.getDecoder().decode(enc)), StandardCharsets.UTF_8);
    }

    private byte[] decryptBytes(byte[] enc) {
        return aes().decrypt(enc);
    }

    private AES aes() {
        String key = integrationProperties.getQrcode().getSecretKey();
        return SecureUtil.aes(key.getBytes(StandardCharsets.UTF_8));
    }
}
