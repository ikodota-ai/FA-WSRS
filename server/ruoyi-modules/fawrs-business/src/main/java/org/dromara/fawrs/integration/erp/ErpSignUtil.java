package org.dromara.fawrs.integration.erp;

import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.digest.HMac;
import cn.hutool.crypto.digest.HmacAlgorithm;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.HashMap;
import java.util.Map;
import java.util.StringJoiner;
import java.util.TreeMap;
import java.util.UUID;

/**
 * ERP 对接签名工具（PRD §8.2）
 * 算法：业务参数 + timestamp + nonce → 按 key 升序 → 拼 k=v&k=v → UPPERCASE(HMAC_SHA256(拼接串, app_secret))
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class ErpSignUtil {

    public static final String HEADER_APP_KEY = "X-App-Key";
    public static final String HEADER_TIMESTAMP = "X-Timestamp";
    public static final String HEADER_NONCE = "X-Nonce";
    public static final String HEADER_SIGN = "X-Sign";

    /** 时间戳容差（秒，误差大于此值拒绝） */
    public static final long TIMESTAMP_TOLERANCE_SECONDS = 300L;

    /**
     * 计算签名（大写十六进制）
     */
    public static String sign(Map<String, String> params, String appSecret) {
        TreeMap<String, String> sorted = new TreeMap<>(params);
        StringJoiner joiner = new StringJoiner("&");
        sorted.forEach((key, value) -> joiner.add(key + "=" + (value == null ? "" : value)));
        HMac hMac = SecureUtil.hmac(HmacAlgorithm.HmacSHA256, appSecret);
        return hMac.digestHex(joiner.toString()).toUpperCase();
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
