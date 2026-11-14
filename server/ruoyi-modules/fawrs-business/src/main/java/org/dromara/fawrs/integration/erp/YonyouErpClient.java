package org.dromara.fawrs.integration.erp;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 用友（Yonyou）适配器（M8-8.4；契约见 docs/ERP-YONYOU-MAPPING.md）
 * 类 OAuth client_credentials：appId/appSecret 换 access_token 缓存复用（40103 自动重取重试一次）；
 * JSON body（数字为 JSON 数字，明细 details 数组）；响应 {code,message,data}，code "00000" 成功；
 * 40404 未建档返回 null（对齐 40401 语义转 OCR 建档）
 * 非 Spring Bean：由 ErpGateway 按租户配置实例化
 */
public class YonyouErpClient implements ErpClient {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final int READ_TIMEOUT_MS = 5000;

    /** 成功码 */
    public static final String CODE_SUCCESS = "00000";
    /** 商品未建档（转 null） */
    public static final String CODE_NOT_FOUND = "40404";
    /** 令牌无效/过期（自动重取重试一次） */
    public static final String CODE_TOKEN_INVALID = "40103";

    private final String baseUrl;
    private final String appId;
    private final String appSecret;

    private String cachedToken;
    private long tokenExpireAtMs;

    public YonyouErpClient(String baseUrl, String appId, String appSecret) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.appId = appId;
        this.appSecret = appSecret;
    }

    @Override
    public ErpProduct fetchProductByBarcode(String barcode) {
        ObjectNode body = OBJECT_MAPPER.createObjectNode().put("barcode", barcode);
        JsonNode resp = postWithAuth("/yonyou/open/api/product/get", body);
        if (CODE_NOT_FOUND.equals(text(resp, "code"))) {
            return null;
        }
        assertSuccess(resp);
        JsonNode data = resp.get("data");
        return new ErpProduct(
            text(data, "barcode"), text(data, "code"), text(data, "name"),
            text(data, "color"), text(data, "size"),
            data.hasNonNull("retailPrice") ? new BigDecimal(data.get("retailPrice").asText()) : null,
            text(data, "imageUrl"));
    }

    @Override
    public String pushSaleOrder(ErpSaleOrder order) {
        ObjectNode body = OBJECT_MAPPER.createObjectNode();
        body.put("billNo", order.orderNo());
        body.put("storeCode", order.storeCode() == null ? "" : order.storeCode());
        body.put("bizDate", order.bizDate() == null ? "" : order.bizDate().format(DateTimeFormatter.ISO_LOCAL_DATE));
        body.put("totalQty", order.totalQty());
        body.put("totalAmount", order.totalAmount() == null ? BigDecimal.ZERO : order.totalAmount());
        body.putPOJO("details", detailsJson(order.items()));
        JsonNode resp = postWithAuth("/yonyou/open/api/saleorder/create", body);
        assertSuccess(resp);
        return resp.get("data").get("erpBillNo").asText();
    }

    @Override
    public String pushReturnOrder(ErpReturnOrder returnOrder) {
        ObjectNode body = OBJECT_MAPPER.createObjectNode();
        body.put("billNo", returnOrder.returnNo());
        body.put("sourceBillNo", returnOrder.sourceOrderNo() == null ? "" : returnOrder.sourceOrderNo());
        body.put("returnType", returnOrder.type() == null ? "" : returnOrder.type());
        body.put("reason", returnOrder.reason() == null ? "" : returnOrder.reason());
        body.putPOJO("details", detailsJson(returnOrder.items()));
        JsonNode resp = postWithAuth("/yonyou/open/api/returnorder/create", body);
        assertSuccess(resp);
        return resp.get("data").get("erpBillNo").asText();
    }

    private synchronized String accessToken() {
        if (cachedToken != null && System.currentTimeMillis() < tokenExpireAtMs - 60_000) {
            return cachedToken;
        }
        ObjectNode body = OBJECT_MAPPER.createObjectNode();
        body.put("appId", appId);
        body.put("appSecret", appSecret);
        JsonNode resp = postRaw("/yonyou/open/auth/token", body, null);
        assertSuccess(resp);
        cachedToken = resp.get("data").get("accessToken").asText();
        tokenExpireAtMs = System.currentTimeMillis() + resp.get("data").path("expiresIn").asLong(7200) * 1000;
        return cachedToken;
    }

    private JsonNode postWithAuth(String path, JsonNode body) {
        JsonNode resp = postRaw(path, body, accessToken());
        if (CODE_TOKEN_INVALID.equals(text(resp, "code"))) {
            synchronized (this) {
                cachedToken = null;
            }
            resp = postRaw(path, body, accessToken());
        }
        return resp;
    }

    private JsonNode postRaw(String path, JsonNode body, String token) {
        HttpRequest request = HttpRequest.post(baseUrl + path)
            .body(body.toString())
            .setConnectionTimeout(CONNECT_TIMEOUT_MS)
            .setReadTimeout(READ_TIMEOUT_MS);
        if (token != null) {
            request.header("access_token", token);
        }
        String respBody;
        try (HttpResponse response = request.execute()) {
            respBody = response.body();
        } catch (Exception e) {
            throw new ErpException("用友 ERP 请求失败：" + baseUrl + path + "（" + e.getMessage() + "）");
        }
        try {
            return OBJECT_MAPPER.readTree(respBody);
        } catch (Exception e) {
            throw new ErpException("用友 ERP 响应非 JSON：" + (respBody == null ? "" : respBody.substring(0, Math.min(200, respBody.length()))));
        }
    }

    private List<Object> detailsJson(List<ErpSaleItem> items) {
        return items.stream().map(item -> {
            ObjectNode node = OBJECT_MAPPER.createObjectNode();
            node.put("barcode", item.barcode());
            node.put("qty", item.qty());
            if (item.unitPrice() != null) {
                node.put("price", item.unitPrice());
            }
            node.put("amount", item.amount());
            return (Object) node;
        }).toList();
    }

    private void assertSuccess(JsonNode resp) {
        if (!CODE_SUCCESS.equals(text(resp, "code"))) {
            throw new ErpException("用友 ERP 返回失败 code=" + text(resp, "code") + " message=" + text(resp, "message"));
        }
    }

    private String text(JsonNode node, String field) {
        return node != null && node.hasNonNull(field) ? node.get(field).asText() : null;
    }
}
