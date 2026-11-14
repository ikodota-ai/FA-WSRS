package org.dromara.fawrs.integration.erp;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

/**
 * Demo ERP 厂商（首批联调对象）：内置商品库 + 签名校验路径演练 + 可配置故障注入
 * 行为与真实适配器一致（三接口 + §8.2 签名），后续替换为 HTTP 适配器即可
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "fawrs.integration.erp.provider", havingValue = "demo", matchIfMissing = true)
public class DemoErpClient implements ErpClient {

    private static final String DEMO_APP_KEY = "fawrs-demo";
    private static final String DEMO_APP_SECRET = "demo-secret-dev-only";

    /** Demo ERP 内置商品库（条码 → 商品资料） */
    private static final Map<String, ErpProduct> DEMO_PRODUCTS = new HashMap<>();

    static {
        DEMO_PRODUCTS.put("ERP000000001", new ErpProduct("ERP000000001", "ERP1001", "ERP-Demo运动鞋",
            "白色", "40", new BigDecimal("259.00"), null));
        DEMO_PRODUCTS.put("ERP000000002", new ErpProduct("ERP000000002", "ERP1002", "ERP-Demo卫衣",
            "灰色", "L", new BigDecimal("329.00"), null));
    }

    private final IntegrationProperties properties;

    @Override
    public ErpProduct fetchProductByBarcode(String barcode) {
        Map<String, String> headers = ErpSignUtil.signedHeaders(DEMO_APP_KEY, DEMO_APP_SECRET,
            Map.of("barcode", barcode));
        ErpProduct product = DEMO_PRODUCTS.get(barcode);
        log.info("[DEMO-ERP] 商品查询 barcode={} sign={}... -> {}", barcode,
            headers.get(ErpSignUtil.HEADER_SIGN).substring(0, 8), product == null ? "未找到" : product.productCode());
        return product;
    }

    @Override
    public String pushSaleOrder(ErpSaleOrder order) {
        if (properties.getErp().getDemo().isFailNextPush()) {
            properties.getErp().getDemo().setFailNextPush(false);
            log.warn("[DEMO-ERP] 故障注入生效：销售单 {} 推送强制失败", order.orderNo());
            throw new ErpException("Demo ERP 故障注入：销售单推送强制失败（orderNo=" + order.orderNo() + "）");
        }
        Map<String, String> headers = ErpSignUtil.signedHeaders(DEMO_APP_KEY, DEMO_APP_SECRET,
            Map.of("order_no", order.orderNo(), "store_code", order.storeCode()));
        String erpOrderNo = "DEMO-ERP-" + order.orderNo();
        log.info("[DEMO-ERP] 销售单接收成功 orderNo={} qty={} amount={} sign={}... -> erpOrderNo={}",
            order.orderNo(), order.totalQty(), order.totalAmount(),
            headers.get(ErpSignUtil.HEADER_SIGN).substring(0, 8), erpOrderNo);
        return erpOrderNo;
    }

    @Override
    public String pushReturnOrder(ErpReturnOrder returnOrder) {
        String erpReturnNo = "DEMO-ERP-R-" + returnOrder.returnNo();
        log.info("[DEMO-ERP] 退货单接收成功 returnNo={} source={} type={} -> erpReturnNo={}",
            returnOrder.returnNo(), returnOrder.sourceOrderNo(), returnOrder.type(), erpReturnNo);
        return erpReturnNo;
    }
}
