package org.dromara.fawrs.integration.pay;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 微信支付 APIv3（Native 扫码充值）：下单签名 / 回调验签 / AES-GCM 解密
 * 凭证留空时所有操作报 501（开发期用 mock provider）
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "fawrs.integration.pay.provider", havingValue = "wechat")
public class WechatPayService implements PayService {

    private static final String API_BASE = "https://api.mch.weixin.qq.com";

    private final IntegrationProperties properties;
    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final SecureRandom random = new SecureRandom();

    private IntegrationProperties.Pay.Wechat config() {
        return properties.getPay().getWechat();
    }

    private void requireCredentials() {
        IntegrationProperties.Pay.Wechat cfg = config();
        if (StringUtils.isBlank(cfg.getMchId()) || StringUtils.isBlank(cfg.getAppId())
            || StringUtils.isBlank(cfg.getApiV3Key()) || StringUtils.isBlank(cfg.getPrivateKey())
            || StringUtils.isBlank(cfg.getMerchantSerialNo())) {
            throw new ServiceException("微信支付凭证未配置（mchId/appId/apiV3Key/privateKey/serialNo），请先在平台配置中心维护", 501);
        }
    }

    @Override
    public String createRechargeOrder(String tenantId, String orderNo, BigDecimal amount, String body, String notifyUrl) {
        requireCredentials();
        int totalFen = amount.multiply(BigDecimal.valueOf(100)).setScale(0, RoundingMode.HALF_UP).intValueExact();
        String realNotifyUrl = StringUtils.blankToDefault(notifyUrl, config().getNotifyUrl());
        String payload = JSONUtil.createObj()
            .set("appid", config().getAppId())
            .set("mchid", config().getMchId())
            .set("description", body)
            .set("out_trade_no", orderNo)
            .set("notify_url", realNotifyUrl)
            .set("amount", JSONUtil.createObj().set("total", totalFen).set("currency", "CNY"))
            .toString();
        String url = "/v3/pay/transactions/native";
        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(API_BASE + url))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("Authorization", buildAuthorization("POST", url, payload))
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            JSONObject result = JSONUtil.parseObj(response.body());
            if (response.statusCode() != 200 || StringUtils.isBlank(result.getStr("code_url"))) {
                log.error("[WECHAT-PAY] 下单失败 status={} body={}", response.statusCode(), response.body());
                throw new ServiceException("微信下单失败：" + result.getStr("message", "未知错误"));
            }
            return result.getStr("code_url");
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            throw new ServiceException("微信下单请求异常：" + e.getMessage());
        }
    }

    /**
     * 通道存活检查（channel-check）：签名调用 GET /v3/certificates 验证商户凭证有效（不产生交易）
     */
    public String checkLiveness() {
        requireCredentials();
        String url = "/v3/certificates";
        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(API_BASE + url))
                .header("Accept", "application/json")
                .header("Authorization", buildAuthorization("GET", url, ""))
                .GET()
                .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                int certs = JSONUtil.parseObj(response.body()).getJSONArray("data").size();
                return "商户凭证有效（微信支付平台证书 " + certs + " 张）";
            }
            String message = JSONUtil.parseObj(response.body()).getStr("message", response.body());
            throw new ServiceException("微信支付凭证校验失败 status=" + response.statusCode() + " " + message);
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            throw new ServiceException("微信支付凭证校验请求异常：" + e.getMessage());
        }
    }

    @Override
    public String queryOrderStatus(String orderNo) {
        requireCredentials();
        String url = "/v3/pay/transactions/out-trade-no/" + orderNo + "?mchid=" + config().getMchId();
        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(API_BASE + url))
                .header("Accept", "application/json")
                .header("Authorization", buildAuthorization("GET", url, ""))
                .GET()
                .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return "error";
            }
            String tradeState = JSONUtil.parseObj(response.body()).getStr("trade_state");
            return "SUCCESS".equals(tradeState) ? "paid" : "unpaid";
        } catch (Exception e) {
            log.error("[WECHAT-PAY] 查询订单异常 orderNo={} : {}", orderNo, e.getMessage());
            return "error";
        }
    }

    @Override
    public PayNotifyResult verifyNotify(Map<String, String> headers, String rawBody) {
        requireCredentials();
        // 1) 验签：timestamp\nnonce\nbody\n 用平台证书公钥
        String timestamp = headerIgnoreCase(headers, "Wechatpay-Timestamp");
        String nonce = headerIgnoreCase(headers, "Wechatpay-Nonce");
        String signature = headerIgnoreCase(headers, "Wechatpay-Signature");
        if (StringUtils.isBlank(timestamp) || StringUtils.isBlank(nonce) || StringUtils.isBlank(signature)) {
            throw new ServiceException("微信回调缺少签名头", 401);
        }
        verifyTimestamp(timestamp);
        String message = timestamp + "\n" + nonce + "\n" + rawBody + "\n";
        String serial = headerIgnoreCase(headers, "Wechatpay-Serial");
        if (!verifySignature(message, signature, serial)) {
            throw new ServiceException("微信回调验签失败", 401);
        }
        // 2) AES-GCM 解密 resource.ciphertext
        JSONObject root = JSONUtil.parseObj(rawBody);
        JSONObject resource = root.getJSONObject("resource");
        if (resource == null) {
            throw new ServiceException("微信回调缺少 resource");
        }
        String plaintext = decryptResource(
            resource.getStr("ciphertext"),
            resource.getStr("nonce"),
            resource.getStr("associated_data"));
        JSONObject data = JSONUtil.parseObj(plaintext);
        if (!Objects.equals(config().getAppId(), data.getStr("appid"))) {
            throw new ServiceException("微信回调 AppID 与平台支付配置不一致", 401);
        }
        if (!Objects.equals(config().getMchId(), data.getStr("mchid"))) {
            throw new ServiceException("微信回调商户号与平台支付配置不一致", 401);
        }
        return new PayNotifyResult(
            data.getStr("out_trade_no"),
            data.getStr("transaction_id"),
            data.getStr("trade_state"),
            data.getJSONObject("amount") == null ? 0 : data.getJSONObject("amount").getInt("total", 0));
    }

    private void verifyTimestamp(String timestamp) {
        try {
            long callbackTime = Long.parseLong(timestamp);
            long now = System.currentTimeMillis() / 1000;
            if (Math.abs(now - callbackTime) > 300) {
                throw new ServiceException("微信回调时间戳已过期", 401);
            }
        } catch (NumberFormatException e) {
            throw new ServiceException("微信回调时间戳不合法", 401);
        }
    }

    /**
     * 商户请求签名（WECHATPAY2-SHA256-RSA2048）
     */
    private String buildAuthorization(String method, String url, String body) throws Exception {
        String nonce = UUID.randomUUID().toString().replace("-", "");
        long timestamp = System.currentTimeMillis() / 1000;
        String message = method + "\n" + url + "\n" + timestamp + "\n" + nonce + "\n" + body + "\n";
        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(loadPrivateKey());
        signer.update(message.getBytes(StandardCharsets.UTF_8));
        String signature = Base64.getEncoder().encodeToString(signer.sign());
        return "WECHATPAY2-SHA256-RSA2048 mchid=\"" + config().getMchId() + "\","
            + "nonce_str=\"" + nonce + "\","
            + "signature=\"" + signature + "\","
            + "timestamp=\"" + timestamp + "\","
            + "serial_no=\"" + config().getMerchantSerialNo() + "\"";
    }

    private boolean verifySignature(String message, String signature, String serial) {
        try {
            String pem = verificationPem(serial);
            if (StringUtils.isBlank(pem)) {
                throw new ServiceException("微信支付验签公钥未配置（platformCert 或 platformPublicKey）", 501);
            }
            String normalized = new String(readPem(pem), StandardCharsets.UTF_8).replace("\\n", "\n");
            PublicKey publicKey;
            if (normalized.contains("BEGIN CERTIFICATE")) {
                CertificateFactory factory = CertificateFactory.getInstance("X.509");
                X509Certificate cert = (X509Certificate) factory.generateCertificate(
                    new ByteArrayInputStream(normalized.getBytes(StandardCharsets.UTF_8)));
                publicKey = cert.getPublicKey();
            } else {
                String keyContent = normalized
                    .replace("-----BEGIN PUBLIC KEY-----", "")
                    .replace("-----END PUBLIC KEY-----", "")
                    .replaceAll("\\s", "");
                publicKey = KeyFactory.getInstance("RSA").generatePublic(
                    new X509EncodedKeySpec(Base64.getDecoder().decode(keyContent)));
            }
            Signature verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(publicKey);
            verifier.update(message.getBytes(StandardCharsets.UTF_8));
            return verifier.verify(Base64.getDecoder().decode(signature));
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            throw new ServiceException("微信回调验签异常：" + e.getMessage(), 401);
        }
    }

    private String verificationPem(String serial) {
        if (StringUtils.isNotBlank(config().getPlatformPublicKey())
            && (StringUtils.isBlank(config().getPlatformCert())
            || StringUtils.isBlank(config().getPlatformPublicKeyId())
            || config().getPlatformPublicKeyId().equals(serial))) {
            return config().getPlatformPublicKey();
        }
        return config().getPlatformCert();
    }

    private String decryptResource(String ciphertext, String nonce, String associatedData) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            SecretKeySpec keySpec = new SecretKeySpec(config().getApiV3Key().getBytes(StandardCharsets.UTF_8), "AES");
            cipher.init(Cipher.DECRYPT_MODE, keySpec, new GCMParameterSpec(128, nonce.getBytes(StandardCharsets.UTF_8)));
            if (StringUtils.isNotBlank(associatedData)) {
                cipher.updateAAD(associatedData.getBytes(StandardCharsets.UTF_8));
            }
            return new String(cipher.doFinal(Base64.getDecoder().decode(ciphertext)), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new ServiceException("微信回调解密失败：" + e.getMessage(), 401);
        }
    }

    private PrivateKey loadPrivateKey() throws Exception {
        byte[] pem = readPem(config().getPrivateKey());
        String content = new String(pem, StandardCharsets.UTF_8)
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replaceAll("\s", "");
        PKCS8EncodedKeySpec keySpec = new PKCS8EncodedKeySpec(Base64.getDecoder().decode(content));
        return KeyFactory.getInstance("RSA").generatePrivate(keySpec);
    }

    /**
     * PEM 读取：支持直接配置内容或文件路径
     */
    private byte[] readPem(String value) throws Exception {
        if (value.contains("-----BEGIN")) {
            return value.getBytes(StandardCharsets.UTF_8);
        }
        return Files.readAllBytes(Path.of(value));
    }

    private String headerIgnoreCase(Map<String, String> headers, String name) {
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue();
            }
        }
        return null;
    }
}
