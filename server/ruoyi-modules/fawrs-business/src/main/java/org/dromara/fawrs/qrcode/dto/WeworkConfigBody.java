package org.dromara.fawrs.qrcode.dto;

public record WeworkConfigBody(String provider, String corpId, String corpSecret, String mchId,
                               String apiV3Key, String contactConfigId, String contactQrUrl, String remark,
                               String agentId, String callbackToken, String callbackAesKey,
                               String contactUserids, String payAgentId, String paySecret,
                               String apiV2Key, String payCertPassword,
                               String transferMode, String transferAppid, String transferSceneId,
                               String transferSceneReport, String merchantPrivateKey,
                               String merchantCertSerial, String wechatpayPublicKeyId,
                               String wechatpayPublicKey, Integer transferSingleMaxFen,
                               String openPlatformAppid) {

    public WeworkConfigBody(String provider, String corpId, String corpSecret, String mchId,
                            String apiV3Key, String contactConfigId, String contactQrUrl, String remark,
                            String agentId, String callbackToken, String callbackAesKey,
                            String contactUserids, String payAgentId, String paySecret,
                            String apiV2Key, String payCertPassword,
                            String transferMode, String transferAppid, String transferSceneId,
                            String transferSceneReport, String merchantPrivateKey,
                            String merchantCertSerial, String wechatpayPublicKeyId,
                            String wechatpayPublicKey, Integer transferSingleMaxFen) {
        this(provider, corpId, corpSecret, mchId, apiV3Key, contactConfigId, contactQrUrl, remark,
            agentId, callbackToken, callbackAesKey, contactUserids, payAgentId, paySecret,
            apiV2Key, payCertPassword, transferMode, transferAppid, transferSceneId,
            transferSceneReport, merchantPrivateKey, merchantCertSerial, wechatpayPublicKeyId,
            wechatpayPublicKey, transferSingleMaxFen, null);
    }

    public WeworkConfigBody(String provider, String corpId, String corpSecret, String mchId,
                            String apiV3Key, String contactConfigId, String contactQrUrl, String remark,
                            String agentId, String callbackToken, String callbackAesKey) {
        this(provider, corpId, corpSecret, mchId, apiV3Key, contactConfigId, contactQrUrl, remark,
            agentId, callbackToken, callbackAesKey, null, null, null, null, null);
    }

    public WeworkConfigBody(String provider, String corpId, String corpSecret, String mchId,
                            String apiV3Key, String contactConfigId, String contactQrUrl, String remark,
                            String agentId, String callbackToken, String callbackAesKey,
                            String contactUserids, String payAgentId, String paySecret,
                            String apiV2Key, String payCertPassword) {
        this(provider, corpId, corpSecret, mchId, apiV3Key, contactConfigId, contactQrUrl, remark,
            agentId, callbackToken, callbackAesKey, contactUserids, payAgentId, paySecret,
            apiV2Key, payCertPassword, null, null, null, null, null, null, null, null, null);
    }
}
