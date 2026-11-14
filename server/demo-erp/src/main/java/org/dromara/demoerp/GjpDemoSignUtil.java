package org.dromara.demoerp;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * 管家婆（GJP）报文形态签名校验（服务端视角，与 FA-WSRS 侧 GjpSignUtil 算法一致，仅用 JDK 实现便于厂商参考）
 * 算法：标量业务参数 + timestamp + nonce → 按 key 升序 → 拼 k1v1k2v2…（无分隔）
 *      → UPPERCASE( MD5( appSecret + 拼接串 + appSecret ) 的 hex )
 */
public final class GjpDemoSignUtil {

    public static final long TIMESTAMP_TOLERANCE_SECONDS = 300L;

    private GjpDemoSignUtil() {
    }

    public static String sign(Map<String, String> params, String appSecret) {
        TreeMap<String, String> sorted = new TreeMap<>(params);
        StringBuilder sb = new StringBuilder(appSecret);
        sorted.forEach((key, value) -> sb.append(key).append(value == null ? "" : value));
        sb.append(appSecret);
        return md5Hex(sb.toString()).toUpperCase();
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

    private static String md5Hex(String data) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("MD5 计算失败", e);
        }
    }
}
