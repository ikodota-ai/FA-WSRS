package org.dromara.fawrs.qrcode.service;

import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.symmetric.AES;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.dto.WeworkConfigBody;
import org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper;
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
import java.util.Objects;

/**
 * 租户级微信凭证管理（PRD §18.9，仿 ErpConfigService：AES 加密存储不落明文，接口脱敏不回传密钥）
 * provider=mock 留空即 Mock 降级；provider=wework 需 corpid/secret/商户号/APIv3 密钥齐全（缺一视为未就绪降级 Mock）
 */
@Service
@RequiredArgsConstructor
public class TenantWeworkConfigService {

    public static final int DEFAULT_TRANSFER_SINGLE_MAX_FEN = 20000;
    public static final int MAX_TRANSFER_SINGLE_FEN = 199999;

    private final TenantWeworkConfigMapper configMapper;
    private final QrcodePaymentOrderMapper paymentOrderMapper;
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
        view.put("openPlatformAppid", config == null ? null : config.getOpenPlatformAppid());
        view.put("mchId", config == null ? null : config.getMchId());
        view.put("transferMode", config == null ? null : config.getTransferMode());
        view.put("transferAppid", config == null ? null : config.getTransferAppid());
        view.put("transferSceneId", config == null ? null : config.getTransferSceneId());
        view.put("transferSceneReport", config == null ? null : config.getTransferSceneReport());
        view.put("merchantCertSerial", config == null ? null : config.getMerchantCertSerial());
        view.put("wechatpayPublicKeyId", config == null ? null : config.getWechatpayPublicKeyId());
        view.put("transferSingleMaxFen", config == null || config.getTransferSingleMaxFen() == null
            ? DEFAULT_TRANSFER_SINGLE_MAX_FEN : config.getTransferSingleMaxFen());
        view.put("contactConfigId", config == null ? null : config.getContactConfigId());
        view.put("contactQrUrl", config == null ? null : config.getContactQrUrl());
        view.put("contactUserids", config == null ? null : config.getContactUserids());
        view.put("remark", config == null ? null : config.getRemark());
        view.put("agentId", config == null ? null : config.getAgentId());
        view.put("payAgentId", config == null ? null : config.getPayAgentId());
        view.put("callbackToken", config == null ? null : config.getCallbackToken());
        view.put("hasCorpSecret", config != null && StringUtils.isNotBlank(config.getCorpSecretEnc()));
        view.put("hasApiV3Key", config != null && StringUtils.isNotBlank(config.getApiV3KeyEnc()));
        view.put("hasMerchantPrivateKey", config != null && StringUtils.isNotBlank(config.getMerchantPrivateKeyEnc()));
        view.put("hasWechatpayPublicKey", config != null && StringUtils.isNotBlank(config.getWechatpayPublicKeyEnc()));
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
     * 兼容旧版整表保存；密钥传空表示保持不变。
     */
    public void save(String tenantId, WeworkConfigBody body) {
        save(tenantId, body, null);
    }

    public void save(String tenantId, WeworkConfigBody body, String section) {
        boolean all = StringUtils.isBlank(section) || "all".equals(section);
        boolean basic = all || "basic".equals(section);
        boolean contact = all || "contact".equals(section);
        boolean payout = all || "payout".equals(section);
        if (!basic && !contact && !payout) {
            throw new ServiceException("不支持的凭证保存分区：" + section);
        }
        TenantWeworkConfig config = getByTenant(tenantId);
        boolean insert = config == null;
        if (insert) {
            config = new TenantWeworkConfig();
            config.setTenantId(tenantId);
            config.setCreateTime(LocalDateTime.now());
            config.setProvider(TenantWeworkConfig.PROVIDER_MOCK);
        }
        if (config.getTransferSingleMaxFen() == null) {
            config.setTransferSingleMaxFen(DEFAULT_TRANSFER_SINGLE_MAX_FEN);
        }
        if (payout) {
            String provider = body.provider() == null ? config.getProvider() : body.provider();
            if (!TenantWeworkConfig.PROVIDER_MOCK.equals(provider)
                && !TenantWeworkConfig.PROVIDER_WEWORK.equals(provider)
                && !TenantWeworkConfig.PROVIDER_WX_TRANSFER.equals(provider)) {
                throw new ServiceException("不支持的发放通道：" + provider
                    + "（可选 mock/wework/wx_transfer）");
            }
            String requestedMchId = body.mchId() == null
                ? config.getMchId() : StringUtils.trimToNull(body.mchId());
            String requestedMode = body.transferMode() == null
                ? config.getTransferMode() : StringUtils.trimToNull(body.transferMode());
            boolean routeChanged = !insert && (!Objects.equals(config.getProvider(), provider)
                || !Objects.equals(config.getMchId(), requestedMchId)
                || !Objects.equals(config.getTransferMode(), requestedMode));
            if (routeChanged && hasNonTerminalPaymentOrders(tenantId)) {
                throw new ServiceException("存在处理中或结果未知的支付单，暂不能切换收款模式、商户号或转账模式；请先同步并终态化原支付单");
            }
            if (TenantWeworkConfig.PROVIDER_WX_TRANSFER.equals(provider)) {
                if (StringUtils.isNotBlank(requestedMode)
                    && !TenantWeworkConfig.TRANSFER_MODE_CONFIRM.equals(requestedMode)
                    && !TenantWeworkConfig.TRANSFER_MODE_AUTO.equals(requestedMode)) {
                    throw new ServiceException("新版商家转账模式只支持 confirm/auto");
                }
                if (StringUtils.isNotBlank(body.transferSceneReport())) {
                    try {
                        JSONUtil.parse(body.transferSceneReport());
                    } catch (Exception e) {
                        throw new ServiceException("转账场景报备信息必须是合法 JSON");
                    }
                }
                int requestedMax = body.transferSingleMaxFen() == null
                    ? config.getTransferSingleMaxFen() : body.transferSingleMaxFen();
                validateSingleMax(requestedMax);
                config.setTransferSingleMaxFen(requestedMax);
            } else if (body.transferSingleMaxFen() != null) {
                validateSingleMax(body.transferSingleMaxFen());
                config.setTransferSingleMaxFen(body.transferSingleMaxFen());
            }
            if (body.transferMode() != null) {
                config.setTransferMode(StringUtils.trimToNull(body.transferMode()));
            }
            if (body.transferAppid() != null) {
                config.setTransferAppid(StringUtils.trimToNull(body.transferAppid()));
            }
            if (body.transferSceneId() != null) {
                config.setTransferSceneId(StringUtils.trimToNull(body.transferSceneId()));
            }
            if (body.transferSceneReport() != null) {
                config.setTransferSceneReport(StringUtils.trimToNull(body.transferSceneReport()));
            }
            if (body.merchantCertSerial() != null) {
                config.setMerchantCertSerial(StringUtils.trimToNull(body.merchantCertSerial()));
            }
            if (body.wechatpayPublicKeyId() != null) {
                config.setWechatpayPublicKeyId(StringUtils.trimToNull(body.wechatpayPublicKeyId()));
            }
            if (body.mchId() != null) {
                config.setMchId(StringUtils.trimToNull(body.mchId()));
            }
            if (body.payAgentId() != null) {
                config.setPayAgentId(StringUtils.trimToNull(body.payAgentId()));
            }
            config.setProvider(provider);
        }
        if (basic) {
            if (body.corpId() != null) {
                config.setCorpId(StringUtils.trimToNull(body.corpId()));
            }
            if (body.openPlatformAppid() != null) {
                config.setOpenPlatformAppid(StringUtils.trimToNull(body.openPlatformAppid()));
            }
            if (body.agentId() != null) {
                config.setAgentId(StringUtils.trimToNull(body.agentId()));
            }
            if (body.callbackToken() != null) {
                config.setCallbackToken(StringUtils.trimToNull(body.callbackToken()));
            }
            if (body.remark() != null) {
                config.setRemark(body.remark());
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
        }
        if (contact) {
            if (body.contactConfigId() != null) {
                config.setContactConfigId(StringUtils.trimToNull(body.contactConfigId()));
            }
            if (body.contactQrUrl() != null) {
                config.setContactQrUrl(StringUtils.trimToNull(body.contactQrUrl()));
            }
            if (body.contactUserids() != null) {
                config.setContactUserids(StringUtils.trimToNull(body.contactUserids()));
            }
        }
        if (payout) {
            if (StringUtils.isNotBlank(body.apiV3Key())) {
                config.setApiV3KeyEnc(encrypt(body.apiV3Key().trim()));
            }
            if (StringUtils.isNotBlank(body.merchantPrivateKey())) {
                config.setMerchantPrivateKeyEnc(encrypt(body.merchantPrivateKey().trim()));
            }
            if (StringUtils.isNotBlank(body.wechatpayPublicKey())) {
                config.setWechatpayPublicKeyEnc(encrypt(body.wechatpayPublicKey().trim()));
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
        }
        config.setUpdateTime(LocalDateTime.now());
        if (insert) {
            configMapper.insert(config);
        } else {
            configMapper.updateById(config);
        }
    }

    private boolean hasNonTerminalPaymentOrders(String tenantId) {
        Long count = TenantHelper.ignore(() -> paymentOrderMapper.selectCount(
            new LambdaQueryWrapper<QrcodePaymentOrder>()
                .eq(QrcodePaymentOrder::getTenantId, tenantId)
                .in(QrcodePaymentOrder::getStatus,
                    QrcodePaymentOrder.STATUS_PROCESSING, QrcodePaymentOrder.STATUS_UNKNOWN)));
        return count != null && count > 0;
    }

    private void validateSingleMax(int singleMaxFen) {
        if (singleMaxFen < 100 || singleMaxFen > MAX_TRANSFER_SINGLE_FEN) {
            throw new ServiceException("单笔转账上限必须在 100～" + MAX_TRANSFER_SINGLE_FEN + " 分之间");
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
        if (config != null && TenantWeworkConfig.PROVIDER_WX_TRANSFER.equals(config.getProvider())) {
            return redpackReady(config);
        }
        return config != null && TenantWeworkConfig.PROVIDER_WEWORK.equals(config.getProvider())
            && StringUtils.isNotBlank(config.getCorpId()) && StringUtils.isNotBlank(config.getCorpSecretEnc())
            && StringUtils.isNotBlank(config.getMchId()) && StringUtils.isNotBlank(config.getApiV3KeyEnc());
    }

    public boolean contactReady(TenantWeworkConfig config) {
        return msgReady(config) && StringUtils.isNotBlank(config.getContactUserids());
    }

    public boolean redpackReady(TenantWeworkConfig config) {
        if (config != null && TenantWeworkConfig.PROVIDER_WX_TRANSFER.equals(config.getProvider())) {
            return missingWxTransferFields(config, null).isEmpty();
        }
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
        if (config != null && TenantWeworkConfig.PROVIDER_WX_TRANSFER.equals(config.getProvider())) {
            return missingWxTransferFields(config, null);
        }
        if (config == null || TenantWeworkConfig.PROVIDER_MOCK.equals(config.getProvider())) {
            return missing;
        }
        if (!TenantWeworkConfig.PROVIDER_WEWORK.equals(config.getProvider())) {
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

    private List<String> missingWxTransferFields(TenantWeworkConfig config, WeworkConfigBody body) {
        List<String> missing = new ArrayList<>();
        if (config == null) {
            missing.add("provider");
            return missing;
        }
        if (!TenantWeworkConfig.TRANSFER_MODE_CONFIRM.equals(config.getTransferMode())
            && !TenantWeworkConfig.TRANSFER_MODE_AUTO.equals(config.getTransferMode())) {
            missing.add("transferMode");
        }
        boolean corpIdPresent = StringUtils.isNotBlank(config.getCorpId())
            || (body != null && StringUtils.isNotBlank(body.corpId()));
        if (!corpIdPresent) {
            missing.add("corpId");
        }
        boolean corpSecretPresent = StringUtils.isNotBlank(config.getCorpSecretEnc())
            || (body != null && StringUtils.isNotBlank(body.corpSecret()));
        if (!corpSecretPresent) {
            missing.add("corpSecret");
        }
        if (StringUtils.isBlank(config.getTransferAppid())) {
            missing.add("transferAppid");
        }
        if (StringUtils.isBlank(config.getMchId())) {
            missing.add("mchId");
        }
        if (StringUtils.isBlank(config.getTransferSceneId())) {
            missing.add("transferSceneId");
        }
        boolean apiV3Present = StringUtils.isNotBlank(config.getApiV3KeyEnc())
            || (body != null && StringUtils.isNotBlank(body.apiV3Key()));
        if (!apiV3Present) {
            missing.add("apiV3Key");
        }
        boolean privateKeyPresent = StringUtils.isNotBlank(config.getMerchantPrivateKeyEnc())
            || (body != null && StringUtils.isNotBlank(body.merchantPrivateKey()));
        if (!privateKeyPresent) {
            missing.add("merchantPrivateKey");
        }
        if (StringUtils.isBlank(config.getMerchantCertSerial())) {
            missing.add("merchantCertSerial");
        }
        if (StringUtils.isBlank(config.getWechatpayPublicKeyId())) {
            missing.add("wechatpayPublicKeyId");
        }
        boolean publicKeyPresent = StringUtils.isNotBlank(config.getWechatpayPublicKeyEnc())
            || (body != null && StringUtils.isNotBlank(body.wechatpayPublicKey()));
        if (!publicKeyPresent) {
            missing.add("wechatpayPublicKey");
        }
        return missing;
    }

    public int singleMaxFen(TenantWeworkConfig config) {
        if (config == null || config.getTransferSingleMaxFen() == null) {
            return DEFAULT_TRANSFER_SINGLE_MAX_FEN;
        }
        return Math.min(config.getTransferSingleMaxFen(), MAX_TRANSFER_SINGLE_FEN);
    }

    public int currentSingleMaxFen() {
        String tenantId = TenantHelper.getTenantId();
        return StringUtils.isBlank(tenantId)
            ? DEFAULT_TRANSFER_SINGLE_MAX_FEN : singleMaxFen(getByTenant(tenantId));
    }

    public void validateAmountLimit(TenantWeworkConfig config, int amountFen) {
        if (amountFen >= MAX_TRANSFER_SINGLE_FEN + 1) {
            throw new ServiceException("本轮未启用收款人姓名校验，单笔红包金额必须低于 200000 分");
        }
        int singleMax = singleMaxFen(config);
        if (amountFen > singleMax) {
            throw new ServiceException("红包金额 " + amountFen + " 分超过租户单笔上限 "
                + singleMax + " 分，请调整活动奖项或转账额度");
        }
    }

    public void validateCurrentAmountLimit(int amountFen) {
        String tenantId = TenantHelper.getTenantId();
        TenantWeworkConfig config = StringUtils.isBlank(tenantId) ? null : getByTenant(tenantId);
        validateAmountLimit(config, amountFen);
    }

    public boolean supportsWeworkIdentity(TenantWeworkConfig config) {
        return config != null && StringUtils.isNotBlank(config.getCorpId())
            && StringUtils.isNotBlank(config.getCorpSecretEnc());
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

    public String merchantPrivateKeyOf(TenantWeworkConfig config) {
        return decrypt(config.getMerchantPrivateKeyEnc());
    }

    public String wechatpayPublicKeyOf(TenantWeworkConfig config) {
        return decrypt(config.getWechatpayPublicKeyEnc());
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
        return supportsWeworkIdentity(config)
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
