package org.dromara.fawrs.qrcode.gateway;

import cn.hutool.crypto.digest.DigestUtil;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

@Component
public class WeworkPaySigner {

    private static final String[] WORKWX_FIELDS = {
        "act_name", "mch_billno", "mch_id", "nonce_str",
        "re_openid", "total_amount", "wxappid"
    };

    public String signPay(Map<String, String> params, String apiV2Key) {
        return sign(params, "key=" + apiV2Key);
    }

    public String signWorkWx(Map<String, String> params, String paySecret) {
        Map<String, String> fixed = new TreeMap<>();
        for (String field : WORKWX_FIELDS) {
            fixed.put(field, params.get(field));
        }
        return sign(fixed, "secret=" + paySecret);
    }

    private String sign(Map<String, String> params, String secretSuffix) {
        TreeMap<String, String> sorted = new TreeMap<>();
        params.forEach((key, value) -> {
            if (key != null && value != null && !value.isEmpty() && !"sign".equals(key)) {
                sorted.put(key, value);
            }
        });
        StringBuilder source = new StringBuilder();
        sorted.forEach((key, value) -> source.append(key).append('=').append(value).append('&'));
        source.append(secretSuffix);
        return DigestUtil.md5Hex(source.toString().getBytes(StandardCharsets.UTF_8)).toUpperCase();
    }
}
