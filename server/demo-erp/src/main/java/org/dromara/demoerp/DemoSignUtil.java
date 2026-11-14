package org.dromara.demoerp;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.StringJoiner;
import java.util.TreeMap;

/**
 * 签名校验（服务端视角，与 FA-WSRS 侧 ErpSignUtil 算法一致，仅用 JDK 实现便于厂商参考）
 * 算法：业务参数 + timestamp + nonce → 按 key 升序 → 拼 k=v&k=v → UPPERCASE(HMAC_SHA256(拼接串, app_secret))
 */
public final class DemoSignUtil {

    public static final long TIMESTAMP_TOLERANCE_SECONDS = 300L;

    private DemoSignUtil() {
    }

    public static String sign(Map<String, String> params, String appSecret) {
        TreeMap<String, String> sorted = new TreeMap<>(params);
        StringJoiner joiner = new StringJoiner("&");
        sorted.forEach((key, value) -> joiner.add(key + "=" + (value == null ? "" : value)));
        return hmacSha256Hex(joiner.toString(), appSecret).toUpperCase();
    }

    public static boolean verify(Map<String, String> bizParams, String timestamp, String nonce,
                                 String expectedSign, String appSecret) {
        if (!verifyTimestamp(timestamp)) {
            return false;
        }
        Map<String, String> all = new HashMap<>(bizParams == null ? Map.of() : bizParams);
        all.put("timestamp", timestamp);
        all.put("nonce", nonce);
        return sign(all, appSecret).equalsIgnoreCase(expectedSign);
    }

    public static boolean verifyTimestamp(String timestamp) {
        try {
            long ts = Long.parseLong(timestamp);
            long now = System.currentTimeMillis() / 1000;
            return Math.abs(now - ts) <= TIMESTAMP_TOLERANCE_SECONDS;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static String hmacSha256Hex(String data, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA256 计算失败", e);
        }
    }
}
