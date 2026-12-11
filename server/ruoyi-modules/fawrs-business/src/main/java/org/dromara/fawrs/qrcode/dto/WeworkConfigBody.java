package org.dromara.fawrs.qrcode.dto;

public record WeworkConfigBody(String provider, String corpId, String corpSecret, String mchId,
                               String apiV3Key, String contactConfigId, String contactQrUrl, String remark,
                               String agentId, String callbackToken, String callbackAesKey,
                               String contactUserids, String payAgentId, String paySecret,
                               String apiV2Key, String payCertPassword) {

    public WeworkConfigBody(String provider, String corpId, String corpSecret, String mchId,
                            String apiV3Key, String contactConfigId, String contactQrUrl, String remark,
                            String agentId, String callbackToken, String callbackAesKey) {
        this(provider, corpId, corpSecret, mchId, apiV3Key, contactConfigId, contactQrUrl, remark,
            agentId, callbackToken, callbackAesKey, null, null, null, null, null);
    }
}
