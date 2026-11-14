package org.dromara.fawrs.integration.erp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * ERP 网关（可插拔适配器；PRD §8 三接口）
 * 首批对接 Demo 厂商（DemoErpClient）；真实厂商（管家婆/用友/金蝶/自定义）按适配器接入
 */
public interface ErpClient {

    /** ① 商品资料查询（我方发起）；查不到返回 null（转 OCR 字段建档） */
    ErpProduct fetchProductByBarcode(String barcode);

    /** ② 销售单提交（我方推送）；成功返回 erp_order_no */
    String pushSaleOrder(ErpSaleOrder order);

    /** ③ 退货单提交（我方推送，M2 启用）；成功返回 ERP 退货单号 */
    String pushReturnOrder(ErpReturnOrder returnOrder);

    /**
     * ERP 商品资料
     */
    record ErpProduct(String barcode, String productCode, String productName, String colorName,
                      String sizeName, BigDecimal retailPrice, String imageUrl) {
    }

    /**
     * 推送销售单报文（PRD §8.3）
     */
    record ErpSaleOrder(String orderNo, String storeCode, LocalDate bizDate,
                        Integer totalQty, BigDecimal totalAmount, List<ErpSaleItem> items) {
    }

    record ErpSaleItem(String barcode, Integer qty, BigDecimal unitPrice, BigDecimal amount) {
    }

    /**
     * 推送退货单报文（PRD §8.3）
     */
    record ErpReturnOrder(String returnNo, String sourceOrderNo, String type, String reason,
                          List<ErpSaleItem> items) {
    }
}
