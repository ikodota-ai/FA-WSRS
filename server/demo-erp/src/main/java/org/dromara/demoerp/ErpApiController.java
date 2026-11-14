package org.dromara.demoerp;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 《ERP 对接标准接口文档》三接口（form 表单提交，签名头校验见 SignVerifyFilter）
 * 通用响应：{code:0} 成功；非 0 失败附 msg
 */
@RestController
@RequestMapping("/erp")
public class ErpApiController {

    private final DemoErpState state;

    public ErpApiController(DemoErpState state) {
        this.state = state;
    }

    /** ① 商品资料查询 */
    @PostMapping("/product/query")
    public Map<String, Object> queryProduct(@RequestParam("barcode") String barcode) {
        if (state.consumeFail("product")) {
            return fail(50001, "Demo ERP 故障注入：商品查询强制失败");
        }
        Map<String, Object> product = state.productOf(barcode);
        if (product == null) {
            return fail(40401, "商品不存在：" + barcode);
        }
        return ok(product);
    }

    /** ② 销售单提交 */
    @PostMapping("/sale/push")
    public Map<String, Object> pushSale(@RequestParam Map<String, String> params) {
        if (state.consumeFail("sale")) {
            return fail(50002, "Demo ERP 故障注入：销售单推送强制失败（orderNo=" + params.get("order_no") + "）");
        }
        String orderNo = params.get("order_no");
        if (orderNo == null || orderNo.isBlank()) {
            return fail(40001, "order_no 不能为空");
        }
        // 幂等：同 order_no 重复推送返回原 ERP 单号
        String erpOrderNo = state.saleOrders().stream()
            .filter(o -> orderNo.equals(o.get("order_no")))
            .map(o -> o.get("erp_order_no"))
            .findFirst()
            .orElse("DEMO-ERP-" + orderNo);
        Map<String, String> record = new LinkedHashMap<>(params);
        record.put("erp_order_no", erpOrderNo);
        record.put("received_at", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        state.saleOrders().add(record);
        return ok(Map.of("erp_order_no", erpOrderNo));
    }

    /** ③ 退货单提交 */
    @PostMapping("/return/push")
    public Map<String, Object> pushReturn(@RequestParam Map<String, String> params) {
        if (state.consumeFail("return")) {
            return fail(50003, "Demo ERP 故障注入：退货单推送强制失败（returnNo=" + params.get("return_no") + "）");
        }
        String returnNo = params.get("return_no");
        if (returnNo == null || returnNo.isBlank()) {
            return fail(40002, "return_no 不能为空");
        }
        String erpReturnNo = state.returnOrders().stream()
            .filter(o -> returnNo.equals(o.get("return_no")))
            .map(o -> o.get("erp_return_no"))
            .findFirst()
            .orElse("DEMO-ERP-R-" + returnNo);
        Map<String, String> record = new LinkedHashMap<>(params);
        record.put("erp_return_no", erpReturnNo);
        record.put("received_at", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        state.returnOrders().add(record);
        return ok(Map.of("erp_return_no", erpReturnNo));
    }

    static Map<String, Object> ok(Object data) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("code", 0);
        resp.put("msg", "ok");
        resp.put("data", data);
        return resp;
    }

    static Map<String, Object> fail(int code, String msg) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("code", code);
        resp.put("msg", msg);
        return resp;
    }
}
