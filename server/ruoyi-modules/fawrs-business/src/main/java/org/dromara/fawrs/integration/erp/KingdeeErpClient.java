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
 * 金蝶（Kingdee）适配器（M8-8.4；契约见 docs/ERP-KINGDEE-MAPPING.md）
 * 类 K3Cloud 会话登录：appId/appSecret 登录换 sessionId 缓存复用（40100 自动重登录重试一次），
 * 业务请求头 kdservice-sessionid；嵌套包络 {Result:{ResponseStatus:{IsSuccess,Errors[]}, Result}}；
 * F 前缀字段 + FEntity 明细数组；40401 未建档返回 null（对齐语义转 OCR 建档）
 * 非 Spring Bean：由 ErpGateway 按租户配置实例化
 */
public class KingdeeErpClient implements ErpClient {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final int READ_TIMEOUT_MS = 5000;

    /** 商品未建档（转 null） */
    public static final String CODE_NOT_FOUND = "40401";
    /** 会话无效/过期（自动重登录重试一次） */
    public static final String CODE_SESSION_INVALID = "40100";

    private final String baseUrl;
    private final String appId;
    private final String appSecret;

    private String cachedSession;
    private long sessionExpireAtMs;

    public KingdeeErpClient(String baseUrl, String appId, String appSecret) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.appId = appId;
        this.appSecret = appSecret;
    }

    @Override
    public ErpProduct fetchProductByBarcode(String barcode) {
        ObjectNode body = OBJECT_MAPPER.createObjectNode().put("FBarcode", barcode);
        JsonNode resp = postWithSession("/kingdee/api/product/query", body);
        if (CODE_NOT_FOUND.equals(firstErrorCode(resp))) {
            return null;
        }
        assertSuccess(resp);
        JsonNode result = resp.at("/Result/Result");
        return new ErpProduct(
            text(result, "FBarcode"), text(result, "FNumber"), text(result, "FName"),
            text(result, "FColor"), text(result, "FSize"),
            result.hasNonNull("FRetailPrice") ? new BigDecimal(result.get("FRetailPrice").asText()) : null,
            text(result, "FImageUrl"));
    }

    @Override
    public String pushSaleOrder(ErpSaleOrder order) {
        ObjectNode body = OBJECT_MAPPER.createObjectNode();
        body.put("FBillNo", order.orderNo());
        body.put("FStoreCode", order.storeCode() == null ? "" : order.storeCode());
        body.put("FDate", order.bizDate() == null ? "" : order.bizDate().format(DateTimeFormatter.ISO_LOCAL_DATE));
        body.put("FTotalQty", order.totalQty());
        body.put("FTotalAmount", order.totalAmount() == null ? BigDecimal.ZERO : order.totalAmount());
        body.putPOJO("FEntity", entityJson(order.items()));
        JsonNode resp = postWithSession("/kingdee/api/saleorder/push", body);
        assertSuccess(resp);
        return resp.at("/Result/Result/FErpBillNo").asText();
    }

    @Override
    public String pushReturnOrder(ErpReturnOrder returnOrder) {
        ObjectNode body = OBJECT_MAPPER.createObjectNode();
        body.put("FBillNo", returnOrder.returnNo());
        body.put("FSourceBillNo", returnOrder.sourceOrderNo() == null ? "" : returnOrder.sourceOrderNo());
        body.put("FReturnType", returnOrder.type() == null ? "" : returnOrder.type());
        body.put("FReason", returnOrder.reason() == null ? "" : returnOrder.reason());
        body.putPOJO("FEntity", entityJson(returnOrder.items()));
        JsonNode resp = postWithSession("/kingdee/api/returnorder/push", body);
        assertSuccess(resp);
        return resp.at("/Result/Result/FErpBillNo").asText();
    }

    private synchronized String sessionId() {
        if (cachedSession != null && System.currentTimeMillis() < sessionExpireAtMs - 60_000) {
            return cachedSession;
        }
        ObjectNode body = OBJECT_MAPPER.createObjectNode();
        body.put("appId", appId);
        body.put("appSecret", appSecret);
        JsonNode resp = postRaw("/kingdee/api/auth/login", body, null);
        assertSuccess(resp);
        cachedSession = resp.at("/Result/Result/sessionId").asText();
        sessionExpireAtMs = System.currentTimeMillis() + resp.at("/Result/Result/expiresIn").asLong(7200) * 1000;
        return cachedSession;
    }

    private JsonNode postWithSession(String path, JsonNode body) {
        JsonNode resp = postRaw(path, body, sessionId());
        if (CODE_SESSION_INVALID.equals(firstErrorCode(resp))) {
            synchronized (this) {
                cachedSession = null;
            }
            resp = postRaw(path, body, sessionId());
        }
        return resp;
    }

    private JsonNode postRaw(String path, JsonNode body, String sessionId) {
        HttpRequest request = HttpRequest.post(baseUrl + path)
            .body(body.toString())
            .setConnectionTimeout(CONNECT_TIMEOUT_MS)
            .setReadTimeout(READ_TIMEOUT_MS);
        if (sessionId != null) {
            request.header("kdservice-sessionid", sessionId);
        }
        String respBody;
        try (HttpResponse response = request.execute()) {
            respBody = response.body();
        } catch (Exception e) {
            throw new ErpException("金蝶 ERP 请求失败：" + baseUrl + path + "（" + e.getMessage() + "）");
        }
        try {
            return OBJECT_MAPPER.readTree(respBody);
        } catch (Exception e) {
            throw new ErpException("金蝶 ERP 响应非 JSON：" + (respBody == null ? "" : respBody.substring(0, Math.min(200, respBody.length()))));
        }
    }

    private List<Object> entityJson(List<ErpSaleItem> items) {
        return items.stream().map(item -> {
            ObjectNode node = OBJECT_MAPPER.createObjectNode();
            node.put("FBarcode", item.barcode());
            node.put("FQty", item.qty());
            if (item.unitPrice() != null) {
                node.put("FPrice", item.unitPrice());
            }
            node.put("FAmount", item.amount());
            return (Object) node;
        }).toList();
    }

    private void assertSuccess(JsonNode resp) {
        if (!resp.at("/Result/ResponseStatus/IsSuccess").asBoolean()) {
            throw new ErpException("金蝶 ERP 返回失败 ErrorCode=" + firstErrorCode(resp)
                + " Message=" + firstErrorMessage(resp));
        }
    }

    private String firstErrorCode(JsonNode resp) {
        JsonNode errors = resp.at("/Result/ResponseStatus/Errors");
        return errors.isArray() && !errors.isEmpty() ? errors.get(0).path("ErrorCode").asText() : null;
    }

    private String firstErrorMessage(JsonNode resp) {
        JsonNode errors = resp.at("/Result/ResponseStatus/Errors");
        return errors.isArray() && !errors.isEmpty() ? errors.get(0).path("Message").asText() : null;
    }

    private String text(JsonNode node, String field) {
        return node != null && node.hasNonNull(field) ? node.get(field).asText() : null;
    }
}
