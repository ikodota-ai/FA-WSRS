package org.dromara.fawrs.integration;

import org.dromara.fawrs.integration.erp.GjpSignUtil;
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
 * 管家婆（GJP）签名工具单测（ERP-GJP-MAPPING.md §1.1：key 升序无分隔拼接 + 前后包 secret + MD5 大写十六进制）
 * 固定向量与 docs/ERP-GJP-MAPPING.md 样例参数一一对应（代码为唯一权威）
 */
@Tag("dev")
class GjpSignUtilTest {

    private static final String SECRET = "gjp-secret-dev-only";

    @Test
    @DisplayName("固定向量①：商品查询参数（FBarcode+nonce+timestamp）")
    void fixedVectorProduct() {
        Map<String, String> params = Map.of(
            "FBarcode", "ERP000000001", "nonce", "abc123", "timestamp", "1700000000");
        assertEquals("3F7E65DE103221E0DD3954EFB52FFB4C", GjpSignUtil.sign(params, SECRET));
    }

    @Test
    @DisplayName("固定向量②：销售单标量参数（FItems 不参与签名）")
    void fixedVectorSaleOrder() {
        Map<String, String> params = Map.of(
            "FBillNo", "SO-TEST-1", "FStoreCode", "S001", "FDate", "2026-10-02",
            "FTotalQty", "2", "FTotalAmount", "518.00", "nonce", "abc123", "timestamp", "1700000000");
        assertEquals("4B9530A990277D0EC940FCE490975DC8", GjpSignUtil.sign(params, SECRET));
    }

    @Test
    @DisplayName("固定向量③：空参数 = MD5(secret+secret)")
    void fixedVectorEmpty() {
        assertEquals("F25C601A27DCAB928CB576790E5BC92F", GjpSignUtil.sign(Map.of(), SECRET));
    }

    @Test
    @DisplayName("参数按 key 升序参与签名：顺序无关")
    void signIsOrderIndependent() {
        Map<String, String> a = Map.of("FBarcode", "69001", "timestamp", "1700000000", "nonce", "abc");
        Map<String, String> b = new HashMap<>();
        b.put("nonce", "abc");
        b.put("FBarcode", "69001");
        b.put("timestamp", "1700000000");
        assertEquals(GjpSignUtil.sign(a, SECRET), GjpSignUtil.sign(b, SECRET));
    }

    @Test
    @DisplayName("签名为 32 位大写十六进制，且随密钥变化")
    void signFormatAndSecret() {
        String sign = GjpSignUtil.sign(Map.of("a", "1"), SECRET);
        assertTrue(sign.matches("^[0-9A-F]{32}$"), "应为 32 位大写十六进制：" + sign);
        assertNotEquals(sign, GjpSignUtil.sign(Map.of("a", "1"), "other-secret"));
    }

    @Test
    @DisplayName("signedHeaders + verify 往返一致；错密钥/超时拒绝")
    void signVerifyRoundtrip() {
        Map<String, String> biz = Map.of("FBillNo", "SO001", "FStoreCode", "S001");
        Map<String, String> headers = GjpSignUtil.signedHeaders("gjp-demo", SECRET, biz);
        assertEquals("gjp-demo", headers.get(GjpSignUtil.HEADER_APP_KEY));
        assertTrue(GjpSignUtil.verify(biz,
            headers.get(GjpSignUtil.HEADER_TIMESTAMP), headers.get(GjpSignUtil.HEADER_NONCE),
            headers.get(GjpSignUtil.HEADER_SIGN), SECRET));
        assertFalse(GjpSignUtil.verify(biz,
            headers.get(GjpSignUtil.HEADER_TIMESTAMP), headers.get(GjpSignUtil.HEADER_NONCE),
            headers.get(GjpSignUtil.HEADER_SIGN), "wrong-secret"));
        String stale = String.valueOf(System.currentTimeMillis() / 1000 - 400);
        assertFalse(GjpSignUtil.verify(biz, stale, headers.get(GjpSignUtil.HEADER_NONCE),
            headers.get(GjpSignUtil.HEADER_SIGN), SECRET), "超 300s 容差应拒绝");
    }
}
