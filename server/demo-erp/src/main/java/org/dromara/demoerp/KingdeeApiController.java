package org.dromara.demoerp;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 金蝶（Kingdee）报文形态接口（M8-8.4 契约测试底座；仅 kingdee profile 装配）
 * 类 K3Cloud：/kingdee/api/auth/login 换 sessionId，业务请求头 kdservice-sessionid 校验见 KingdeeSessionFilter；
 * 嵌套包络 {Result:{ResponseStatus:{IsSuccess,Errors:[{ErrorCode,Message}]}, Result:{...}}}；F 前缀字段 + FEntity 明细
 */
@Profile("kingdee")
@RestController
@RequestMapping("/kingdee/api")
public class KingdeeApiController {

    private static final long SESSION_TTL_SECONDS = 7200L;

    private final DemoErpState state;

    public KingdeeApiController(DemoErpState state) {
        this.state = state;
    }

    /** 会话登录（appId/appSecret → sessionId） */
    @PostMapping("/auth/login")
    public Map<String, Object> login(@RequestBody JsonNode body) {
        String appId = body.path("appId").asText("");
        String appSecret = body.path("appSecret").asText("");
        String secret = state.secretOf(appId);
        if (secret == null || !secret.equals(appSecret)) {
            return fail("40101", "凭证错误");
        }
        String sessionId = state.issueKingdeeSession(SESSION_TTL_SECONDS);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sessionId", sessionId);
        result.put("expiresIn", SESSION_TTL_SECONDS);
        return ok(result);
    }

    /** ① 商品资料查询（未建档 40401） */
    @PostMapping("/product/query")
    public Map<String, Object> queryProduct(@RequestBody JsonNode body) {
        if (state.consumeFail("product")) {
            return fail("50001", "金蝶故障注入：商品查询强制失败");
        }
        String barcode = body.path("FBarcode").asText("");
        Map<String, Object> product = state.productOf(barcode);
        if (product == null) {
            return fail("40401", "商品未建档：" + barcode);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("FBarcode", product.get("barcode"));
        result.put("FNumber", product.get("product_code"));
        result.put("FName", product.get("product_name"));
        result.put("FColor", product.get("color_name"));
        result.put("FSize", product.get("size_name"));
        result.put("FRetailPrice", product.get("retail_price"));
        result.put("FImageUrl", product.get("image_url"));
        return ok(result);
    }

    /** ② 销售单提交（幂等：同 FBillNo 重复推送返回原单号） */
    @PostMapping("/saleorder/push")
    public Map<String, Object> pushSaleOrder(@RequestBody JsonNode body) {
        String billNo = body.path("FBillNo").asText("");
        if (state.consumeFail("sale")) {
            return fail("50001", "金蝶故障注入：销售单推送强制失败（FBillNo=" + billNo + "）");
        }
        if (billNo.isBlank()) {
            return fail("40001", "FBillNo 不能为空");
        }
        String erpBillNo = state.saleOrders().stream()
            .filter(o -> billNo.equals(o.get("order_no")))
            .map(o -> o.get("erp_order_no"))
            .findFirst()
            .orElse("KD-S-" + billNo);
        Map<String, String> record = new LinkedHashMap<>();
        record.put("order_no", billNo);
        record.put("store_code", body.path("FStoreCode").asText(""));
        record.put("biz_date", body.path("FDate").asText(""));
        record.put("total_qty", body.path("FTotalQty").asText(""));
        record.put("total_amount", body.path("FTotalAmount").asText(""));
        record.put("items", body.path("FEntity").toString());
        record.put("erp_order_no", erpBillNo);
        record.put("received_at", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        state.saleOrders().add(record);
        return ok(Map.of("FErpBillNo", erpBillNo));
    }

    /** ③ 退货单提交（幂等同上） */
    @PostMapping("/returnorder/push")
    public Map<String, Object> pushReturnOrder(@RequestBody JsonNode body) {
        String billNo = body.path("FBillNo").asText("");
        if (state.consumeFail("return")) {
            return fail("50001", "金蝶故障注入：退货单推送强制失败（FBillNo=" + billNo + "）");
        }
        if (billNo.isBlank()) {
            return fail("40001", "FBillNo 不能为空");
        }
        String erpBillNo = state.returnOrders().stream()
            .filter(o -> billNo.equals(o.get("return_no")))
            .map(o -> o.get("erp_return_no"))
            .findFirst()
            .orElse("KD-R-" + billNo);
        Map<String, String> record = new LinkedHashMap<>();
        record.put("return_no", billNo);
        record.put("source_order_no", body.path("FSourceBillNo").asText(""));
        record.put("type", body.path("FReturnType").asText(""));
        record.put("reason", body.path("FReason").asText(""));
        record.put("items", body.path("FEntity").toString());
        record.put("erp_return_no", erpBillNo);
        record.put("received_at", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        state.returnOrders().add(record);
        return ok(Map.of("FErpBillNo", erpBillNo));
    }

    static Map<String, Object> ok(Object result) {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("IsSuccess", true);
        status.put("Errors", List.of());
        Map<String, Object> inner = new LinkedHashMap<>();
        inner.put("ResponseStatus", status);
        inner.put("Result", result);
        return Map.of("Result", inner);
    }

    static Map<String, Object> fail(String errorCode, String message) {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("IsSuccess", false);
        status.put("Errors", List.of(Map.of("ErrorCode", errorCode, "Message", message)));
        Map<String, Object> inner = new LinkedHashMap<>();
        inner.put("ResponseStatus", status);
        inner.put("Result", null);
        return Map.of("Result", inner);
    }
}
