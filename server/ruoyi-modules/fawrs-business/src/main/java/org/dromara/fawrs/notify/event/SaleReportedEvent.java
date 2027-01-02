package org.dromara.fawrs.notify.event;

public record SaleReportedEvent(
    String tenantId,
    Long orderId,
    String orderNo,
    Long salespersonId,
    String salespersonName,
    int totalQty
) {
}
