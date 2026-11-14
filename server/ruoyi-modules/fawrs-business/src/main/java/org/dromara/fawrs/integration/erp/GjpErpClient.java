package org.dromara.fawrs.integration.erp;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 管家婆（GJP）适配器（M8；契约见 docs/ERP-GJP-MAPPING.md）
 * JSON body 提交（标量字段一律 JSON 字符串），MD5 签名头 appkey/timestamp/nonce/sign；
 * 响应 {success, errorCode, errorDesc, result}；GJP-404 未建档返回 null（对齐 40401 语义转 OCR 建档）
 * 非 Spring Bean：由 ErpGateway 按租户配置实例化
 */
public class GjpErpClient implements ErpClient {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final int READ_TIMEOUT_MS = 5000;

    /** 商品未建档错误码（仅商品查询；转 null 不抛异常） */
    public static final String ERROR_NOT_FOUND = "GJP-404";

    private final String baseUrl;
    private final String appKey;
    private final String appSecret;

    public GjpErpClient(String baseUrl, String appKey, String appSecret) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.appKey = appKey;
        this.appSecret = appSecret;
    }

    @Override
    public ErpProduct fetchProductByBarcode(String barcode) {
        JsonNode resp = post("/gjp/api/product/get", Map.of("FBarcode", barcode), null);
        if (ERROR_NOT_FOUND.equals(text(resp, "errorCode"))) {
            return null;
        }
        assertSuccess(resp);
        JsonNode result = resp.get("result");
        return new ErpProduct(
            text(result, "FBarcode"), text(result, "FNumber"), text(result, "FName"),
            text(result, "FColor"), text(result, "FSize"),
            result.hasNonNull("FRetailPrice") ? new BigDecimal(result.get("FRetailPrice").asText()) : null,
            text(result, "FImageUrl"));
    }

    @Override
    public String pushSaleOrder(ErpSaleOrder order) {
        Map<String, String> scalar = new HashMap<>();
        scalar.put("FBillNo", order.orderNo());
        scalar.put("FStoreCode", order.storeCode() == null ? "" : order.storeCode());
        scalar.put("FDate", order.bizDate() == null ? "" : order.bizDate().format(DateTimeFormatter.ISO_LOCAL_DATE));
        scalar.put("FTotalQty", String.valueOf(order.totalQty()));
        scalar.put("FTotalAmount", order.totalAmount() == null ? "0" : order.totalAmount().toPlainString());
        JsonNode resp = post("/gjp/api/saleorder/create", scalar, order.items());
        assertSuccess(resp);
        return resp.get("result").get("FErpBillNo").asText();
    }

    @Override
    public String pushReturnOrder(ErpReturnOrder returnOrder) {
        Map<String, String> scalar = new HashMap<>();
        scalar.put("FBillNo", returnOrder.returnNo());
        scalar.put("FSourceBillNo", returnOrder.sourceOrderNo() == null ? "" : returnOrder.sourceOrderNo());
        scalar.put("FReturnType", returnOrder.type() == null ? "" : returnOrder.type());
        scalar.put("FReason", returnOrder.reason() == null ? "" : returnOrder.reason());
        JsonNode resp = post("/gjp/api/returnorder/create", scalar, returnOrder.items());
        assertSuccess(resp);
        return resp.get("result").get("FErpBillNo").asText();
    }

    private JsonNode post(String path, Map<String, String> scalarParams, List<ErpSaleItem> items) {
        Map<String, String> headers = GjpSignUtil.signedHeaders(appKey, appSecret, scalarParams);
        ObjectNode body = OBJECT_MAPPER.createObjectNode();
        scalarParams.forEach(body::put);
        if (items != null) {
            body.putPOJO("FItems", items.stream().map(item -> {
                Map<String, Object> map = new HashMap<String, Object>();
                map.put("FBarcode", item.barcode());
                map.put("FQty", item.qty());
                if (item.unitPrice() != null) {
                    map.put("FPrice", item.unitPrice());
                }
                map.put("FAmount", item.amount());
                return map;
            }).toList());
        }
        String respBody;
        try (HttpResponse response = HttpRequest.post(baseUrl + path)
            .body(body.toString())
            .headerMap(headers, false)
            .setConnectionTimeout(CONNECT_TIMEOUT_MS)
            .setReadTimeout(READ_TIMEOUT_MS)
            .execute()) {
            respBody = response.body();
        } catch (Exception e) {
            throw new ErpException("GJP 请求失败：" + baseUrl + path + "（" + e.getMessage() + "）");
        }
        try {
            return OBJECT_MAPPER.readTree(respBody);
        } catch (Exception e) {
            throw new ErpException("GJP 响应非 JSON：" + (respBody == null ? "" : respBody.substring(0, Math.min(200, respBody.length()))));
        }
    }

    private void assertSuccess(JsonNode resp) {
        if (!resp.path("success").asBoolean()) {
            throw new ErpException("GJP 返回失败 errorCode=" + text(resp, "errorCode")
                + " errorDesc=" + text(resp, "errorDesc"));
        }
    }

    private String text(JsonNode node, String field) {
        return node != null && node.hasNonNull(field) ? node.get(field).asText() : null;
    }
}
