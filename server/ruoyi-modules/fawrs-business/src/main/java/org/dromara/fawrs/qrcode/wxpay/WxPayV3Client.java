package org.dromara.fawrs.qrcode.wxpay;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

@Component
public class WxPayV3Client {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(20);
    private static final long MAX_RESPONSE_SKEW_SECONDS = 300;

    private final IntegrationProperties properties;
    private final WxPayV3Signer signer;
    private final HttpClient httpClient;

    public WxPayV3Client(IntegrationProperties properties, WxPayV3Signer signer) {
        this.properties = properties;
        this.signer = signer;
        this.httpClient = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
    }

    public JSONObject post(WxPayV3Credentials credentials, String path, Object body) {
        String requestBody = body == null ? "" : JSONUtil.toJsonStr(body);
        return execute("POST", credentials, path, requestBody);
    }

    public JSONObject get(WxPayV3Credentials credentials, String path) {
        return execute("GET", credentials, path, "");
    }

    private JSONObject execute(String method, WxPayV3Credentials credentials,
                               String path, String requestBody) {
        String authorization = signer.authorization(credentials, method, path, requestBody);
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(payBase() + path))
            .timeout(REQUEST_TIMEOUT)
            .header("Accept", "application/json")
            .header("Content-Type", "application/json; charset=UTF-8")
            .header("Authorization", authorization)
            .header("User-Agent", "FA-WRS-QRCode/1.0");
        if ("GET".equals(method)) {
            builder.GET();
        } else {
            builder.POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8));
        }

        HttpResponse<String> response;
        try {
            response = httpClient.send(builder.build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw transportError("微信支付请求被中断", e);
        } catch (Exception e) {
            throw transportError("微信支付网络请求异常：" + e.getClass().getSimpleName(), e);
        }

        int status = response.statusCode();
        String responseBody = response.body();
        if (status < 200 || status >= 300) {
            JSONObject error = parseObject(responseBody);
            String code = error == null ? null : error.getStr("code");
            String message = error == null ? null : error.getStr("message");
            throw new WxPayV3Exception("微信支付接口返回 HTTP " + status + " "
                + StringUtils.blankToDefault(code, "UNKNOWN") + " "
                + StringUtils.blankToDefault(message, "") + " path=" + path,
                status, code, status >= 500);
        }
        verifyResponse(credentials, response, responseBody);
        JSONObject result = parseObject(responseBody);
        if (result == null) {
            throw new WxPayV3Exception("微信支付响应不是合法 JSON path=" + path,
                status, "INVALID_RESPONSE", true);
        }
        return result;
    }

    private void verifyResponse(WxPayV3Credentials credentials,
                                HttpResponse<String> response, String body) {
        String timestamp = response.headers().firstValue("Wechatpay-Timestamp").orElse(null);
        String nonce = response.headers().firstValue("Wechatpay-Nonce").orElse(null);
        String signature = response.headers().firstValue("Wechatpay-Signature").orElse(null);
        if (StringUtils.isAnyBlank(timestamp, nonce, signature)) {
            throw new WxPayV3Exception("微信支付响应缺少验签头", 200, "SIGNATURE_MISSING", true);
        }
        try {
            long responseTime = Long.parseLong(timestamp);
            if (Math.abs(Instant.now().getEpochSecond() - responseTime) > MAX_RESPONSE_SKEW_SECONDS) {
                throw new WxPayV3Exception("微信支付响应时间戳超出允许范围", 200,
                    "TIMESTAMP_EXPIRED", true);
            }
        } catch (NumberFormatException e) {
            throw new WxPayV3Exception("微信支付响应时间戳不合法", 200,
                "TIMESTAMP_INVALID", true);
        }
        if (!signer.verify(timestamp, nonce, body, signature, credentials.wechatpayPublicKeyPem())) {
            throw new WxPayV3Exception("微信支付响应验签失败", 200, "SIGNATURE_INVALID", true);
        }
    }

    private JSONObject parseObject(String body) {
        if (StringUtils.isBlank(body)) {
            return null;
        }
        try {
            return JSONUtil.parseObj(body);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String payBase() {
        String base = properties.getQrcode().getPayApiBase();
        return StringUtils.blankToDefault(base, "https://api.mch.weixin.qq.com").replaceAll("/$", "");
    }

    private WxPayV3Exception transportError(String message, Exception cause) {
        return new WxPayV3Exception(message, 0, "TRANSPORT_ERROR", true);
    }
}
