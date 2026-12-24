package org.dromara.fawrs.qrcode.wxpay;

import org.dromara.common.core.exception.ServiceException;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.io.ByteArrayInputStream;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

@Component
public class WxPayV3Signer {

    public String sign(String method, String canonicalPath, String timestamp,
                       String nonce, String body, String privateKeyPem) {
        String canonical = method + "\n" + canonicalPath + "\n" + timestamp + "\n"
            + nonce + "\n" + (body == null ? "" : body) + "\n";
        try {
            Signature signer = Signature.getInstance("SHA256withRSA");
            signer.initSign(privateKey(privateKeyPem));
            signer.update(canonical.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(signer.sign());
        } catch (Exception e) {
            throw new ServiceException("微信支付商户私钥无效或签名失败：" + e.getMessage());
        }
    }

    public String authorization(WxPayV3Credentials credentials, String method,
                                String canonicalPath, String body) {
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        String nonce = UUID.randomUUID().toString().replace("-", "");
        return authorization(credentials, method, canonicalPath, timestamp, nonce, body);
    }

    public String authorization(WxPayV3Credentials credentials, String method,
                                String canonicalPath, String timestamp, String nonce, String body) {
        String signature = sign(method, canonicalPath, timestamp, nonce, body,
            credentials.merchantPrivateKeyPem());
        return "WECHATPAY2-SHA256-RSA2048 "
            + "mchid=\"" + credentials.mchId() + "\","
            + "nonce_str=\"" + nonce + "\","
            + "signature=\"" + signature + "\","
            + "timestamp=\"" + timestamp + "\","
            + "serial_no=\"" + credentials.merchantSerialNo() + "\"";
    }

    public boolean verify(String timestamp, String nonce, String body,
                          String signature, String publicKeyPem) {
        try {
            Signature verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(publicKey(publicKeyPem));
            String canonical = timestamp + "\n" + nonce + "\n" + (body == null ? "" : body) + "\n";
            verifier.update(canonical.getBytes(StandardCharsets.UTF_8));
            return verifier.verify(Base64.getDecoder().decode(signature));
        } catch (Exception e) {
            return false;
        }
    }

    private PrivateKey privateKey(String pem) throws Exception {
        byte[] bytes = keyBytes(pem);
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(bytes));
    }

    private PublicKey publicKey(String pem) throws Exception {
        String normalized = pem == null ? "" : pem.replace("\\n", "\n");
        if (normalized.contains("BEGIN CERTIFICATE")) {
            return CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(normalized.getBytes(StandardCharsets.UTF_8)))
                .getPublicKey();
        }
        return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(keyBytes(pem)));
    }

    private byte[] keyBytes(String pem) {
        if (pem == null) {
            throw new IllegalArgumentException("privateKeyPem is required");
        }
        String normalized = pem.replace("\\n", "\n")
            .replaceAll("-----BEGIN [^-]+-----", "")
            .replaceAll("-----END [^-]+-----", "")
            .replaceAll("\\s", "");
        return Base64.getDecoder().decode(normalized);
    }
}
