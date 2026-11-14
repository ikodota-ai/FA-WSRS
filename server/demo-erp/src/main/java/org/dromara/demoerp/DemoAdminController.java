package org.dromara.demoerp;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Demo 管理口（联调辅助，非对接接口）：故障注入 / 已收单据核查 / 商品库 / 凭证
 */
@RestController
@RequestMapping("/demo-erp/admin")
public class DemoAdminController {

    private final DemoErpState state;

    public DemoAdminController(DemoErpState state) {
        this.state = state;
    }

    /** 故障注入：type=sale|return|product，count=强制失败次数（0=清除） */
    @PostMapping("/fault")
    public Map<String, Object> fault(@RequestParam("type") String type,
                                     @RequestParam(value = "count", defaultValue = "1") int count) {
        state.setFailCount(type, count);
        return ErpApiController.ok(Map.of("type", type, "remaining", state.failCountOf(type)));
    }

    /** 已接收单据与故障计数核查 */
    @GetMapping("/state")
    public Map<String, Object> state() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("saleOrders", state.saleOrders());
        data.put("returnOrders", state.returnOrders());
        data.put("failSale", state.failCountOf("sale"));
        data.put("failReturn", state.failCountOf("return"));
        data.put("failProduct", state.failCountOf("product"));
        data.put("yonyouTokenIssues", state.yonyouTokenIssues());
        data.put("kingdeeLogins", state.kingdeeLogins());
        return ErpApiController.ok(data);
    }

    /** 吊销某形态全部令牌/会话（type=yonyou|kingdee；演练客户端自动重取） */
    @PostMapping("/revoke-auth")
    public Map<String, Object> revokeAuth(@RequestParam("type") String type) {
        state.revokeAuth(type);
        return ErpApiController.ok(Map.of("type", type, "revoked", true));
    }

    /** 内置商品库 */
    @GetMapping("/products")
    public Map<String, Object> products() {
        return ErpApiController.ok(state.products());
    }

    /** 动态登记凭证（联调多方时） */
    @PostMapping("/credential")
    public Map<String, Object> credential(@RequestParam("appKey") String appKey,
                                          @RequestParam("appSecret") String appSecret) {
        state.putCredential(appKey, appSecret);
        return ErpApiController.ok(Map.of("appKey", appKey));
    }

    /** 清空已收单据与故障计数 */
    @PostMapping("/reset")
    public Map<String, Object> reset() {
        state.reset();
        return ErpApiController.ok(Map.of("reset", true));
    }
}
