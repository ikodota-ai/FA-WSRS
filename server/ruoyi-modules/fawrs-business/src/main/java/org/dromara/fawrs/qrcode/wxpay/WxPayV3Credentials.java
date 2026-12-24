package org.dromara.fawrs.qrcode.wxpay;

public record WxPayV3Credentials(
    String mchId,
    String merchantSerialNo,
    String merchantPrivateKeyPem,
    String apiV3Key,
    String wechatpayPublicKeyId,
    String wechatpayPublicKeyPem
) {
}
