package org.dromara.fawrs.notify.event;

public record WarehouseShipExceptionEvent(
    String tenantId,
    Long shipmentId,
    String shipmentNo,
    Long mallOrderId,
    String externalOrderNo,
    Long operatorUserId,
    String operatorName,
    int exceptionCount
) {
}
