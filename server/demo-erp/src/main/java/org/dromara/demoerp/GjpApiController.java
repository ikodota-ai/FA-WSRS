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
 * 管家婆（GJP）报文形态三接口（M8 契约测试底座；仅 gjp profile 装配）
 * JSON body 提交（标量字段一律 JSON 字符串），签名头校验见 GjpSignVerifyFilter；
 * 通用响应：{success:true, errorCode:"", errorDesc:"", result:{}}；success=false 时 errorCode/errorDesc 描述失败
 */
@Profile("gjp")
@RestController
@RequestMapping("/gjp/api")
public class GjpApiController {

    private final DemoErpState state;

    public GjpApiController(DemoErpState state) {
        this.state = state;
    }

    /** ① 商品资料查询（未建档返回 GJP-404，对齐 ErpClient 契约 null 语义） */
    @PostMapping("/product/get")
    public Map<String, Object> getProduct(@RequestBody JsonNode body) {
        if (state.consumeFail("product")) {
            return fail("GJP-500", "GJP 故障注入：商品查询强制失败");
        }
        String barcode = body.path("FBarcode").asText("");
        Map<String, Object> product = state.productOf(barcode);
        if (product == null) {
            return fail("GJP-404", "商品未建档：" + barcode);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("FBarcode", product.get("barcode"));
        result.put("FNumber", product.get("product_code"));
        result.put("FName", product.get("product_name"));
        result.put("FColor", product.get("color_name"));
        result.put("FSize", product.get("size_name"));
        result.put("FRetailPrice", String.valueOf(product.get("retail_price")));
        result.put("FImageUrl", product.get("image_url"));
        return ok(result);
    }

    /** ② 销售单创建（幂等：同 FBillNo 重复推送返回原 ERP 单号） */
    @PostMapping("/saleorder/create")
    public Map<String, Object> createSaleOrder(@RequestBody JsonNode body) {
        String billNo = body.path("FBillNo").asText("");
        if (state.consumeFail("sale")) {
            return fail("GJP-500", "GJP 故障注入：销售单推送强制失败（FBillNo=" + billNo + "）");
        }
        if (billNo.isBlank()) {
            return fail("GJP-400", "FBillNo 不能为空");
        }
        String erpBillNo = state.saleOrders().stream()
            .filter(o -> billNo.equals(o.get("order_no")))
            .map(o -> o.get("erp_order_no"))
            .findFirst()
            .orElse("GJP-S-" + billNo);
        Map<String, String> record = new LinkedHashMap<>();
        record.put("order_no", billNo);
        record.put("store_code", body.path("FStoreCode").asText(""));
        record.put("biz_date", body.path("FDate").asText(""));
        record.put("total_qty", body.path("FTotalQty").asText(""));
        record.put("total_amount", body.path("FTotalAmount").asText(""));
        record.put("items", body.path("FItems").toString());
        record.put("erp_order_no", erpBillNo);
        record.put("received_at", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        state.saleOrders().add(record);
        return ok(Map.of("FErpBillNo", erpBillNo));
    }

    /** ③ 退货单创建（幂等同上） */
    @PostMapping("/returnorder/create")
    public Map<String, Object> createReturnOrder(@RequestBody JsonNode body) {
        String billNo = body.path("FBillNo").asText("");
        if (state.consumeFail("return")) {
            return fail("GJP-500", "GJP 故障注入：退货单推送强制失败（FBillNo=" + billNo + "）");
        }
        if (billNo.isBlank()) {
            return fail("GJP-400", "FBillNo 不能为空");
        }
        String erpBillNo = state.returnOrders().stream()
            .filter(o -> billNo.equals(o.get("return_no")))
            .map(o -> o.get("erp_return_no"))
            .findFirst()
            .orElse("GJP-R-" + billNo);
        Map<String, String> record = new LinkedHashMap<>();
        record.put("return_no", billNo);
        record.put("source_order_no", body.path("FSourceBillNo").asText(""));
        record.put("type", body.path("FReturnType").asText(""));
        record.put("reason", body.path("FReason").asText(""));
        record.put("items", body.path("FItems").toString());
        record.put("erp_return_no", erpBillNo);
        record.put("received_at", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        state.returnOrders().add(record);
        return ok(Map.of("FErpBillNo", erpBillNo));
    }

    static Map<String, Object> ok(Object result) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("success", true);
        resp.put("errorCode", "");
        resp.put("errorDesc", "");
        resp.put("result", result);
        return resp;
    }

    static Map<String, Object> fail(String errorCode, String errorDesc) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("success", false);
        resp.put("errorCode", errorCode);
        resp.put("errorDesc", errorDesc);
        return resp;
    }
}
