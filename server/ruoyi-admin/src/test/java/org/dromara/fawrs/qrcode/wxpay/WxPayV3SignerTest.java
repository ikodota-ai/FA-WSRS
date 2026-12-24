package org.dromara.fawrs.qrcode.wxpay;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class WxPayV3SignerTest {

    @Test
    void signsCanonicalRequestWithSha256Rsa() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();
        String privateKeyPem = "-----BEGIN PRIVATE KEY-----\n"
            + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8))
                .encodeToString(keyPair.getPrivate().getEncoded())
            + "\n-----END PRIVATE KEY-----\n";

        String signature = new WxPayV3Signer().sign("POST",
            "/v3/fund-app/mch-transfer/transfer-bills", "1760000000",
            "test-nonce", "{\"appid\":\"wx-test\"}", privateKeyPem);

        String canonical = "POST\n/v3/fund-app/mch-transfer/transfer-bills\n1760000000\n"
            + "test-nonce\n{\"appid\":\"wx-test\"}\n";
        Signature verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(keyPair.getPublic());
        verifier.update(canonical.getBytes(StandardCharsets.UTF_8));
        assertTrue(verifier.verify(Base64.getDecoder().decode(signature)));
    }

    @Test
    void buildsWechatpayAuthorizationHeader() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();
        String privateKeyPem = "-----BEGIN PRIVATE KEY-----\n"
            + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8))
                .encodeToString(keyPair.getPrivate().getEncoded())
            + "\n-----END PRIVATE KEY-----\n";
        WxPayV3Credentials credentials = new WxPayV3Credentials(
            "1600000001", "CERT-SERIAL", privateKeyPem, "api-v3-key",
            "PUB-KEY-ID", null);

        String header = new WxPayV3Signer().authorization(credentials, "GET",
            "/v3/fund-app/mch-transfer/transfer-bills/out-bill-no/B1?mch_id=1600000001",
            "1760000000", "nonce-1", "");

        assertTrue(header.startsWith("WECHATPAY2-SHA256-RSA2048 "));
        assertTrue(header.contains("mchid=\"1600000001\""));
        assertTrue(header.contains("serial_no=\"CERT-SERIAL\""));
        assertTrue(header.contains("timestamp=\"1760000000\""));
        assertTrue(header.contains("nonce_str=\"nonce-1\""));
        assertEquals(5, header.chars().filter(ch -> ch == ',').count() + 1);
    }
}
