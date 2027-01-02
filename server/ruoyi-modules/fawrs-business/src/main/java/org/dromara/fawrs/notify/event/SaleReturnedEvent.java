package org.dromara.fawrs.notify.event;

public record SaleReturnedEvent(
    String tenantId,
    Long returnId,
    String returnNo,
    Long orderId,
    String orderNo,
    int totalQty
) {
}
