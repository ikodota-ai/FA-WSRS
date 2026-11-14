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
import java.util.Map;

/**
 * 用友（Yonyou）报文形态接口（M8-8.4 契约测试底座；仅 yonyou profile 装配）
 * 类 OAuth client_credentials：/yonyou/open/auth/token 换 access_token，业务请求头校验见 YonyouAuthFilter；
 * 通用响应：{code:"00000", message:"success", data:{}}；非 00000 失败
 */
@Profile("yonyou")
@RestController
@RequestMapping("/yonyou/open")
public class YonyouApiController {

    private static final long TOKEN_TTL_SECONDS = 7200L;

    private final DemoErpState state;

    public YonyouApiController(DemoErpState state) {
        this.state = state;
    }

    /** 令牌换取（appId/appSecret → access_token） */
    @PostMapping("/auth/token")
    public Map<String, Object> token(@RequestBody JsonNode body) {
        String appId = body.path("appId").asText("");
        String appSecret = body.path("appSecret").asText("");
        String secret = state.secretOf(appId);
        if (secret == null || !secret.equals(appSecret)) {
            return fail("40100", "凭证错误");
        }
        String token = state.issueYonyouToken(TOKEN_TTL_SECONDS);
        return ok(Map.of("accessToken", token, "expiresIn", TOKEN_TTL_SECONDS));
    }

    /** ① 商品资料查询（未建档 40404） */
    @PostMapping("/api/product/get")
    public Map<String, Object> getProduct(@RequestBody JsonNode body) {
        if (state.consumeFail("product")) {
            return fail("50000", "用友故障注入：商品查询强制失败");
        }
        String barcode = body.path("barcode").asText("");
        Map<String, Object> product = state.productOf(barcode);
        if (product == null) {
            return fail("40404", "商品未建档：" + barcode);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("barcode", product.get("barcode"));
        data.put("code", product.get("product_code"));
        data.put("name", product.get("product_name"));
        data.put("color", product.get("color_name"));
        data.put("size", product.get("size_name"));
        data.put("retailPrice", product.get("retail_price"));
        data.put("imageUrl", product.get("image_url"));
        return ok(data);
    }

    /** ② 销售单创建（幂等：同 billNo 重复推送返回原单号） */
    @PostMapping("/api/saleorder/create")
    public Map<String, Object> createSaleOrder(@RequestBody JsonNode body) {
        String billNo = body.path("billNo").asText("");
        if (state.consumeFail("sale")) {
            return fail("50000", "用友故障注入：销售单推送强制失败（billNo=" + billNo + "）");
        }
        if (billNo.isBlank()) {
            return fail("40000", "billNo 不能为空");
        }
        String erpBillNo = state.saleOrders().stream()
            .filter(o -> billNo.equals(o.get("order_no")))
            .map(o -> o.get("erp_order_no"))
            .findFirst()
            .orElse("YY-S-" + billNo);
        Map<String, String> record = new LinkedHashMap<>();
        record.put("order_no", billNo);
        record.put("store_code", body.path("storeCode").asText(""));
        record.put("biz_date", body.path("bizDate").asText(""));
        record.put("total_qty", body.path("totalQty").asText(""));
        record.put("total_amount", body.path("totalAmount").asText(""));
        record.put("items", body.path("details").toString());
        record.put("erp_order_no", erpBillNo);
        record.put("received_at", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        state.saleOrders().add(record);
        return ok(Map.of("erpBillNo", erpBillNo));
    }

    /** ③ 退货单创建（幂等同上） */
    @PostMapping("/api/returnorder/create")
    public Map<String, Object> createReturnOrder(@RequestBody JsonNode body) {
        String billNo = body.path("billNo").asText("");
        if (state.consumeFail("return")) {
            return fail("50000", "用友故障注入：退货单推送强制失败（billNo=" + billNo + "）");
        }
        if (billNo.isBlank()) {
            return fail("40000", "billNo 不能为空");
        }
        String erpBillNo = state.returnOrders().stream()
            .filter(o -> billNo.equals(o.get("return_no")))
            .map(o -> o.get("erp_return_no"))
            .findFirst()
            .orElse("YY-R-" + billNo);
        Map<String, String> record = new LinkedHashMap<>();
        record.put("return_no", billNo);
        record.put("source_order_no", body.path("sourceBillNo").asText(""));
        record.put("type", body.path("returnType").asText(""));
        record.put("reason", body.path("reason").asText(""));
        record.put("items", body.path("details").toString());
        record.put("erp_return_no", erpBillNo);
        record.put("received_at", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        state.returnOrders().add(record);
        return ok(Map.of("erpBillNo", erpBillNo));
    }

    static Map<String, Object> ok(Object data) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("code", "00000");
        resp.put("message", "success");
        resp.put("data", data);
        return resp;
    }

    static Map<String, Object> fail(String code, String message) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("code", code);
        resp.put("message", message);
        return resp;
    }
}
