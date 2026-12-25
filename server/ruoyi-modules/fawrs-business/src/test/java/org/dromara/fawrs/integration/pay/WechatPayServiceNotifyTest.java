package org.dromara.fawrs.integration.pay;

import cn.hutool.json.JSONUtil;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("dev")
class WechatPayServiceNotifyTest {

    private static final String MCH_ID = "1900000001";
    private static final String APP_ID = "wx1234567890";
    private static final String API_V3_KEY = "0123456789abcdef0123456789abcdef";
    private static final String PUBLIC_KEY_ID = "PUB_KEY_ID_TEST";

    private IntegrationProperties properties;
    private KeyPair platformKeyPair;
    private WechatPayService payService;

    @BeforeEach
    void setUp() throws Exception {
        platformKeyPair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        properties = new IntegrationProperties();
        IntegrationProperties.Pay.Wechat config = properties.getPay().getWechat();
        config.setMchId(MCH_ID);
        config.setAppId(APP_ID);
        config.setApiV3Key(API_V3_KEY);
        config.setMerchantSerialNo("MERCHANT_SERIAL");
        config.setPrivateKey("unused-in-notify-verification");
        config.setPlatformPublicKey(publicKeyPem(platformKeyPair));
        config.setPlatformPublicKeyId(PUBLIC_KEY_ID);
        payService = new WechatPayService(properties);
    }

    @Test
    void acceptsValidCallbackSignedByWechatPayPublicKey() throws Exception {
        Callback callback = callback(APP_ID, MCH_ID, System.currentTimeMillis() / 1000);

        PayService.PayNotifyResult result = payService.verifyNotify(callback.headers(), callback.body());

        assertEquals("PO1001", result.outTradeNo());
        assertEquals("4200000001", result.transactionId());
        assertEquals("SUCCESS", result.tradeState());
        assertEquals(100, result.amountTotal());
    }

    @Test
    void rejectsCallbackForAnotherAppId() throws Exception {
        Callback callback = callback("wxother", MCH_ID, System.currentTimeMillis() / 1000);

        assertThrows(ServiceException.class, () -> payService.verifyNotify(callback.headers(), callback.body()));
    }

    @Test
    void rejectsCallbackForAnotherMerchant() throws Exception {
        Callback callback = callback(APP_ID, "1900000002", System.currentTimeMillis() / 1000);

        assertThrows(ServiceException.class, () -> payService.verifyNotify(callback.headers(), callback.body()));
    }

    @Test
    void rejectsStaleCallbackTimestamp() throws Exception {
        Callback callback = callback(APP_ID, MCH_ID, System.currentTimeMillis() / 1000 - 301);

        assertThrows(ServiceException.class, () -> payService.verifyNotify(callback.headers(), callback.body()));
    }

    private Callback callback(String appId, String mchId, long timestamp) throws Exception {
        String plaintext = JSONUtil.createObj()
            .set("appid", appId)
            .set("mchid", mchId)
            .set("out_trade_no", "PO1001")
            .set("transaction_id", "4200000001")
            .set("trade_state", "SUCCESS")
            .set("amount", JSONUtil.createObj().set("total", 100))
            .toString();
        String nonce = "callback-nonce";
        String associatedData = "transaction";
        String resourceNonce = "resource-nonce";
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(API_V3_KEY.getBytes(StandardCharsets.UTF_8), "AES"),
            new GCMParameterSpec(128, resourceNonce.getBytes(StandardCharsets.UTF_8)));
        cipher.updateAAD(associatedData.getBytes(StandardCharsets.UTF_8));
        String ciphertext = Base64.getEncoder().encodeToString(cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8)));
        String body = JSONUtil.createObj()
            .set("id", "evt-1")
            .set("resource", JSONUtil.createObj()
                .set("associated_data", associatedData)
                .set("nonce", resourceNonce)
                .set("ciphertext", ciphertext))
            .toString();
        String signature = sign(timestamp + "\n" + nonce + "\n" + body + "\n");
        Map<String, String> headers = new HashMap<>();
        headers.put("Wechatpay-Timestamp", String.valueOf(timestamp));
        headers.put("Wechatpay-Nonce", nonce);
        headers.put("Wechatpay-Signature", signature);
        headers.put("Wechatpay-Serial", PUBLIC_KEY_ID);
        return new Callback(body, headers);
    }

    private String sign(String message) throws Exception {
        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(platformKeyPair.getPrivate());
        signer.update(message.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(signer.sign());
    }

    private String publicKeyPem(KeyPair keyPair) {
        String body = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8))
            .encodeToString(keyPair.getPublic().getEncoded());
        return "-----BEGIN PUBLIC KEY-----\n" + body + "\n-----END PUBLIC KEY-----";
    }

    private record Callback(String body, Map<String, String> headers) {
    }
}
