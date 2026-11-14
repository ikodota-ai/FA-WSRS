package org.dromara.fawrs.integration.erp;

import cn.hutool.crypto.SecureUtil;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * 管家婆（GJP）签名工具（M8；契约见 docs/ERP-GJP-MAPPING.md §1.1）
 * 算法：标量业务参数 + timestamp + nonce → 按 key 升序 → 拼 k1v1k2v2…（无分隔）
 *      → UPPERCASE( MD5( appSecret + 拼接串 + appSecret ) 的 hex )
 * 数组/对象字段（如 FItems）不参与签名
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class GjpSignUtil {

    public static final String HEADER_APP_KEY = "appkey";
    public static final String HEADER_TIMESTAMP = "timestamp";
    public static final String HEADER_NONCE = "nonce";
    public static final String HEADER_SIGN = "sign";

    /** 时间戳容差（秒，误差大于此值拒绝；待真实账号确认） */
    public static final long TIMESTAMP_TOLERANCE_SECONDS = 300L;

    /**
     * 计算签名（大写十六进制 MD5）
     */
    public static String sign(Map<String, String> params, String appSecret) {
        TreeMap<String, String> sorted = new TreeMap<>(params);
        StringBuilder sb = new StringBuilder(appSecret);
        sorted.forEach((key, value) -> sb.append(key).append(value == null ? "" : value));
        sb.append(appSecret);
        return SecureUtil.md5(sb.toString()).toUpperCase();
    }

    /**
     * 生成一组带签名的请求头（业务参数并入签名计算）
     */
    public static Map<String, String> signedHeaders(String appKey, String appSecret, Map<String, String> bizParams) {
        Map<String, String> all = new HashMap<>(bizParams == null ? Map.of() : bizParams);
        String timestamp = String.valueOf(System.currentTimeMillis() / 1000);
        String nonce = UUID.randomUUID().toString().replace("-", "");
        all.put("timestamp", timestamp);
        all.put("nonce", nonce);
        Map<String, String> headers = new HashMap<>();
        headers.put(HEADER_APP_KEY, appKey);
        headers.put(HEADER_TIMESTAMP, timestamp);
        headers.put(HEADER_NONCE, nonce);
        headers.put(HEADER_SIGN, sign(all, appSecret));
        return headers;
    }

    /**
     * 校验请求头签名（服务端视角）
     */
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

    /**
     * 时间戳校验（秒级，误差 >300s 拒绝）
     */
    public static boolean verifyTimestamp(String timestamp) {
        try {
            long ts = Long.parseLong(timestamp);
            long now = System.currentTimeMillis() / 1000;
            return Math.abs(now - ts) <= TIMESTAMP_TOLERANCE_SECONDS;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
