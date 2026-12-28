package org.dromara.fawrs.sales.service;

import java.time.LocalDateTime;

/** 销售提交的外部来源与补报控制项；普通门店上报使用 normal()。 */
public record SaleSubmitOptions(
    Long importBatchId,
    String externalMchId,
    String externalOrderNo,
    String externalPayloadHash,
    LocalDateTime externalSaleTime,
    boolean allowEmptySalespersons
) {

    public static SaleSubmitOptions normal() {
        return new SaleSubmitOptions(null, null, null, null, null, false);
    }

    public static SaleSubmitOptions manualMall(Long importBatchId, String externalMchId,
                                               String externalOrderNo, String externalPayloadHash,
                                               LocalDateTime externalSaleTime) {
        return new SaleSubmitOptions(importBatchId, externalMchId, externalOrderNo,
            externalPayloadHash, externalSaleTime, true);
    }
}
