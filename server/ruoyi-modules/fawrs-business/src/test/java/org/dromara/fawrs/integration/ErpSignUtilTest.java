package org.dromara.fawrs.integration;

import org.dromara.fawrs.integration.erp.ErpSignUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ERP 签名工具单测（PRD §8.2：key 升序拼接 + HMAC-SHA256 大写十六进制 + 时间戳容差 300s）
 */
@Tag("dev")
class ErpSignUtilTest {

    @Test
    @DisplayName("参数按 key 升序参与签名：顺序无关")
    void signIsOrderIndependent() {
        Map<String, String> a = Map.of("barcode", "69001", "timestamp", "1700000000", "nonce", "abc");
        Map<String, String> b = new HashMap<>();
        b.put("nonce", "abc");
        b.put("timestamp", "1700000000");
        b.put("barcode", "69001");
        assertEquals(ErpSignUtil.sign(a, "secret"), ErpSignUtil.sign(b, "secret"));
    }

    @Test
    @DisplayName("签名为大写十六进制，且随密钥变化")
    void signFormatAndSecret() {
        String sign = ErpSignUtil.sign(Map.of("a", "1"), "secret");
        assertTrue(sign.matches("^[0-9A-F]{64}$"), "应为 64 位大写十六进制：" + sign);
        assertNotEquals(sign, ErpSignUtil.sign(Map.of("a", "1"), "other-secret"));
    }

    @Test
    @DisplayName("signedHeaders + verify 往返一致；错密钥/超时拒绝")
    void signVerifyRoundtrip() {
        Map<String, String> biz = Map.of("order_no", "SO001", "store_code", "S001");
        Map<String, String> headers = ErpSignUtil.signedHeaders("fawrs-demo", "demo-secret", biz);
        assertEquals("fawrs-demo", headers.get(ErpSignUtil.HEADER_APP_KEY));
        assertTrue(ErpSignUtil.verify(biz,
            headers.get(ErpSignUtil.HEADER_TIMESTAMP), headers.get(ErpSignUtil.HEADER_NONCE),
            headers.get(ErpSignUtil.HEADER_SIGN), "demo-secret"));
        assertFalse(ErpSignUtil.verify(biz,
            headers.get(ErpSignUtil.HEADER_TIMESTAMP), headers.get(ErpSignUtil.HEADER_NONCE),
            headers.get(ErpSignUtil.HEADER_SIGN), "wrong-secret"));
    }

    @Test
    @DisplayName("时间戳容差：300s 内放行，超出拒绝，非法值拒绝")
    void timestampTolerance() {
        long now = System.currentTimeMillis() / 1000;
        assertTrue(ErpSignUtil.verifyTimestamp(String.valueOf(now)));
        assertTrue(ErpSignUtil.verifyTimestamp(String.valueOf(now - 299)));
        assertFalse(ErpSignUtil.verifyTimestamp(String.valueOf(now - 301)));
        assertFalse(ErpSignUtil.verifyTimestamp("not-a-number"));
    }

    @Test
    @DisplayName("固定签名样例互验（与《ERP 对接标准接口文档》§2.3 一致）")
    void fixedDocVector() {
        Map<String, String> params = new HashMap<>();
        params.put("barcode", "ERP000000001");
        params.put("timestamp", "1700000000");
        params.put("nonce", "abc123");
        assertEquals("8160946E216F4402FC228798B9325ECB2E41B7787136B2282087AA7F8239E10E",
            ErpSignUtil.sign(params, "demo-secret-dev-only"));
    }
}
