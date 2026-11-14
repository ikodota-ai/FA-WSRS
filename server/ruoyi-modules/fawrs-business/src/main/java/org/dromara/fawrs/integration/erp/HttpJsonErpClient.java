package org.dromara.fawrs.integration.erp;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 通用 HTTP JSON + HMAC-SHA256 适配器（PRD §8；随系统交付《ERP 对接标准接口文档》）
 * 非 Spring Bean：由 ErpGateway 按租户配置实例化；报文 form 表单提交，签名头 X-App-Key/X-Timestamp/X-Nonce/X-Sign
 */
public class HttpJsonErpClient implements ErpClient {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final int READ_TIMEOUT_MS = 5000;

    private final String baseUrl;
    private final String appKey;
    private final String appSecret;

    public HttpJsonErpClient(String baseUrl, String appKey, String appSecret) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.appKey = appKey;
        this.appSecret = appSecret;
    }

    @Override
    public ErpProduct fetchProductByBarcode(String barcode) {
        JsonNode resp = post("/erp/product/query", Map.of("barcode", barcode));
        if (resp.get("code").asInt() == 40401) {
            return null;
        }
        assertSuccess(resp);
        JsonNode data = resp.get("data");
        return new ErpProduct(
            text(data, "barcode"), text(data, "product_code"), text(data, "product_name"),
            text(data, "color_name"), text(data, "size_name"),
            data.hasNonNull("retail_price") ? new BigDecimal(data.get("retail_price").asText()) : null,
            text(data, "image_url"));
    }

    @Override
    public String pushSaleOrder(ErpSaleOrder order) {
        Map<String, String> params = new HashMap<>();
        params.put("order_no", order.orderNo());
        params.put("store_code", order.storeCode() == null ? "" : order.storeCode());
        params.put("biz_date", order.bizDate() == null ? "" : order.bizDate().format(DateTimeFormatter.ISO_LOCAL_DATE));
        params.put("total_qty", String.valueOf(order.totalQty()));
        params.put("total_amount", order.totalAmount() == null ? "0" : order.totalAmount().toPlainString());
        params.put("items", itemsJson(order.items()));
        JsonNode resp = post("/erp/sale/push", params);
        assertSuccess(resp);
        return resp.get("data").get("erp_order_no").asText();
    }

    @Override
    public String pushReturnOrder(ErpReturnOrder returnOrder) {
        Map<String, String> params = new HashMap<>();
        params.put("return_no", returnOrder.returnNo());
        params.put("source_order_no", returnOrder.sourceOrderNo() == null ? "" : returnOrder.sourceOrderNo());
        params.put("type", returnOrder.type() == null ? "" : returnOrder.type());
        params.put("reason", returnOrder.reason() == null ? "" : returnOrder.reason());
        params.put("items", itemsJson(returnOrder.items()));
        JsonNode resp = post("/erp/return/push", params);
        assertSuccess(resp);
        return resp.get("data").get("erp_return_no").asText();
    }

    private JsonNode post(String path, Map<String, String> bizParams) {
        Map<String, String> headers = ErpSignUtil.signedHeaders(appKey, appSecret, bizParams);
        String body;
        try (HttpResponse response = HttpRequest.post(baseUrl + path)
            .form(new HashMap<>(bizParams))
            .headerMap(headers, false)
            .setConnectionTimeout(CONNECT_TIMEOUT_MS)
            .setReadTimeout(READ_TIMEOUT_MS)
            .execute()) {
            body = response.body();
        } catch (Exception e) {
            throw new ErpException("ERP 请求失败：" + baseUrl + path + "（" + e.getMessage() + "）");
        }
        try {
            return OBJECT_MAPPER.readTree(body);
        } catch (Exception e) {
            throw new ErpException("ERP 响应非 JSON：" + (body == null ? "" : body.substring(0, Math.min(200, body.length()))));
        }
    }

    private void assertSuccess(JsonNode resp) {
        int code = resp.has("code") ? resp.get("code").asInt() : -1;
        if (code != 0) {
            throw new ErpException("ERP 返回失败 code=" + code + " msg=" + (resp.has("msg") ? resp.get("msg").asText() : ""));
        }
    }

    private String itemsJson(List<ErpSaleItem> items) {
        try {
            List<Map<String, Object>> list = items.stream().map(item -> {
                Map<String, Object> map = new LinkedHashMap<String, Object>();
                map.put("barcode", item.barcode());
                map.put("qty", item.qty());
                if (item.unitPrice() != null) {
                    map.put("unit_price", item.unitPrice());
                }
                map.put("amount", item.amount());
                return map;
            }).collect(Collectors.toList());
            return OBJECT_MAPPER.writeValueAsString(list);
        } catch (Exception e) {
            throw new ErpException("ERP 报文序列化失败：" + e.getMessage());
        }
    }

    private String text(JsonNode node, String field) {
        return node.hasNonNull(field) ? node.get(field).asText() : null;
    }
}
