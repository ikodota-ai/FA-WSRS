package org.dromara.fawrs.notify.event;

public record CommissionPayoutResultEvent(
    String tenantId,
    Long payoutId,
    String payoutNo,
    Long salespersonId,
    String salespersonName,
    String status,
    Integer amountFen,
    String failReason
) {
}
