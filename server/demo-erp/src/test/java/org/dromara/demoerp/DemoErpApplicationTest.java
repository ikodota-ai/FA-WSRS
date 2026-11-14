package org.dromara.demoerp;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Demo ERP 自测：三接口 + 签名校验 + 固定签名样例互验 + 故障注入 + 幂等
 */
@Tag("dev")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DemoErpApplicationTest {

    private static final String APP_KEY = "fawrs-demo";
    private static final String APP_SECRET = "demo-secret-dev-only";

    @Autowired
    private TestRestTemplate restTemplate;

    @BeforeEach
    void reset() {
        restTemplate.postForEntity("/demo-erp/admin/reset", null, Map.class);
    }

    @Test
    @DisplayName("固定签名样例互验（与《ERP 对接标准接口文档》一致）")
    void fixedSignVector() {
        Map<String, String> params = new HashMap<>();
        params.put("barcode", "ERP000000001");
        params.put("timestamp", "1700000000");
        params.put("nonce", "abc123");
        assertEquals("8160946E216F4402FC228798B9325ECB2E41B7787136B2282087AA7F8239E10E",
            DemoSignUtil.sign(params, APP_SECRET));
    }

    @Test
    @DisplayName("商品查询：签名通过返回商品；签名错误/时间戳过期拒绝")
    void productQuery() {
        Map<String, Object> ok = signedPost("/erp/product/query", Map.of("barcode", "ERP000000001"));
        assertEquals(0, ok.get("code"));
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) ok.get("data");
        assertEquals("ERP1001", data.get("product_code"));
        assertEquals("ERP-Demo运动鞋", data.get("product_name"));

        Map<String, Object> notFound = signedPost("/erp/product/query", Map.of("barcode", "NO_SUCH_BARCODE"));
        assertEquals(40401, notFound.get("code"));

        Map<String, Object> badSign = signedPost("/erp/product/query", Map.of("barcode", "ERP000000001"),
            String.valueOf(System.currentTimeMillis() / 1000), "n1", "DEADBEEF");
        assertEquals(40102, badSign.get("code"));

        Map<String, Object> staleTs = signedPost("/erp/product/query", Map.of("barcode", "ERP000000001"),
            "1600000000", null, null);
        assertEquals(40102, staleTs.get("code"));

        Map<String, Object> unknownKey = signedPost("/erp/product/query", Map.of("barcode", "ERP000000001"),
            null, null, null, "no-such-key", APP_SECRET);
        assertEquals(40101, unknownKey.get("code"));
    }

    @Test
    @DisplayName("销售单推送：成功回写 erp_order_no + 同单号幂等")
    void salePush() {
        Map<String, String> params = saleParams("SO-TEST-001");
        Map<String, Object> ok = signedPost("/erp/sale/push", params);
        assertEquals(0, ok.get("code"));
        @SuppressWarnings("unchecked")
        String erpOrderNo = (String) ((Map<String, Object>) ok.get("data")).get("erp_order_no");
        assertEquals("DEMO-ERP-SO-TEST-001", erpOrderNo);

        Map<String, Object> again = signedPost("/erp/sale/push", params);
        @SuppressWarnings("unchecked")
        String erpOrderNo2 = (String) ((Map<String, Object>) again.get("data")).get("erp_order_no");
        assertEquals(erpOrderNo, erpOrderNo2);
    }

    @Test
    @DisplayName("退货单推送：成功回写 erp_return_no")
    void returnPush() {
        Map<String, String> params = new HashMap<>();
        params.put("return_no", "SR-TEST-001");
        params.put("source_order_no", "SO-TEST-001");
        params.put("type", "partial");
        params.put("reason", "尺码不合适");
        params.put("items", "[{\"barcode\":\"ERP000000001\",\"qty\":1}]");
        Map<String, Object> ok = signedPost("/erp/return/push", params);
        assertEquals(0, ok.get("code"));
        @SuppressWarnings("unchecked")
        String erpReturnNo = (String) ((Map<String, Object>) ok.get("data")).get("erp_return_no");
        assertEquals("DEMO-ERP-R-SR-TEST-001", erpReturnNo);
    }

    @Test
    @DisplayName("故障注入：销售单强制失败一次后恢复；管理口可核查已收单据")
    void faultInjection() {
        restTemplate.postForEntity("/demo-erp/admin/fault?type=sale&count=1", null, Map.class);

        Map<String, Object> failed = signedPost("/erp/sale/push", saleParams("SO-TEST-002"));
        assertEquals(50002, failed.get("code"));
        assertTrue(String.valueOf(failed.get("msg")).contains("故障注入"));

        Map<String, Object> ok = signedPost("/erp/sale/push", saleParams("SO-TEST-002"));
        assertEquals(0, ok.get("code"));

        ResponseEntity<Map<String, Object>> state = restTemplate.exchange("/demo-erp/admin/state",
            HttpMethod.GET, null, new ParameterizedTypeReference<>() {
            });
        assertNotNull(state.getBody());
        @SuppressWarnings("unchecked")
        java.util.List<Object> saleOrders = (java.util.List<Object>)
            ((Map<String, Object>) state.getBody().get("data")).get("saleOrders");
        assertEquals(1, saleOrders.size());
    }

    private Map<String, String> saleParams(String orderNo) {
        Map<String, String> params = new HashMap<>();
        params.put("order_no", orderNo);
        params.put("store_code", "S001");
        params.put("biz_date", "2026-10-02");
        params.put("total_qty", "2");
        params.put("total_amount", "518.00");
        params.put("items", "[{\"barcode\":\"ERP000000001\",\"qty\":2,\"unit_price\":259.00,\"amount\":518.00}]");
        return params;
    }

    private Map<String, Object> signedPost(String path, Map<String, String> bizParams) {
        return signedPost(path, bizParams, null, null, null);
    }

    private Map<String, Object> signedPost(String path, Map<String, String> bizParams,
                                           String timestamp, String nonce, String forcedSign) {
        return signedPost(path, bizParams, timestamp, nonce, forcedSign, APP_KEY, APP_SECRET);
    }

    private Map<String, Object> signedPost(String path, Map<String, String> bizParams,
                                           String timestamp, String nonce, String forcedSign,
                                           String appKey, String appSecret) {
        String ts = timestamp == null ? String.valueOf(System.currentTimeMillis() / 1000) : timestamp;
        String nc = nonce == null ? UUID.randomUUID().toString().replace("-", "") : nonce;
        Map<String, String> all = new HashMap<>(bizParams);
        all.put("timestamp", ts);
        all.put("nonce", nc);
        String sign = forcedSign == null ? DemoSignUtil.sign(all, appSecret) : forcedSign;

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        headers.set("X-App-Key", appKey);
        headers.set("X-Timestamp", ts);
        headers.set("X-Nonce", nc);
        headers.set("X-Sign", sign);
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        bizParams.forEach(form::add);
        ResponseEntity<Map<String, Object>> resp = restTemplate.exchange(path, HttpMethod.POST,
            new HttpEntity<>(form, headers), new ParameterizedTypeReference<>() {
            });
        return resp.getBody();
    }
}
