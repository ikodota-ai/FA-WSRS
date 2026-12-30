package org.dromara.fawrs.sales.service;

import java.time.LocalDateTime;

/** 销售提交的外部来源与补报控制项；普通门店上报使用 normal()。 */
public record SaleSubmitOptions(
    Long importBatchId,
    String externalMchId,
    String externalOrderNo,
    String externalPayloadHash,
    LocalDateTime externalSaleTime,
    boolean allowEmptySalespersons,
    String businessChannel,
    Long warehouseId,
    Long attributionStoreId,
    Long attributionSalespersonId,
    Long mallOrderId
) {
    public static final String CHANNEL_STORE = "STORE";
    public static final String CHANNEL_WAREHOUSE = "WAREHOUSE";
    public static final String CHANNEL_MALL = "MALL";

    public SaleSubmitOptions(Long importBatchId, String externalMchId, String externalOrderNo,
                             String externalPayloadHash, LocalDateTime externalSaleTime,
                             boolean allowEmptySalespersons) {
        this(importBatchId, externalMchId, externalOrderNo, externalPayloadHash,
            externalSaleTime, allowEmptySalespersons, CHANNEL_STORE, null, null, null, null);
    }

    public SaleSubmitOptions(Long importBatchId, String externalMchId, String externalOrderNo,
                             String externalPayloadHash, LocalDateTime externalSaleTime,
                             boolean allowEmptySalespersons, String businessChannel) {
        this(importBatchId, externalMchId, externalOrderNo, externalPayloadHash,
            externalSaleTime, allowEmptySalespersons, businessChannel, null, null, null, null);
    }

    public static SaleSubmitOptions normal() {
        return new SaleSubmitOptions(null, null, null, null, null, false);
    }

    public static SaleSubmitOptions warehouse() {
        return new SaleSubmitOptions(null, null, null, null, null, true, CHANNEL_WAREHOUSE);
    }

    public static SaleSubmitOptions manualMall(Long importBatchId, String externalMchId,
                                               String externalOrderNo, String externalPayloadHash,
                                               LocalDateTime externalSaleTime) {
        return new SaleSubmitOptions(importBatchId, externalMchId, externalOrderNo,
            externalPayloadHash, externalSaleTime, true, CHANNEL_MALL);
    }

    public static SaleSubmitOptions mallShipment(Long mallOrderId, Long warehouseId,
                                                 Long attributionStoreId,
                                                 Long attributionSalespersonId) {
        return new SaleSubmitOptions(null, null, null, null, null, true, CHANNEL_MALL,
            warehouseId, attributionStoreId, attributionSalespersonId, mallOrderId);
    }
}
