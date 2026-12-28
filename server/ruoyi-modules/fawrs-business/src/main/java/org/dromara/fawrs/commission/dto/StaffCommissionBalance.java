package org.dromara.fawrs.commission.dto;

public record StaffCommissionBalance(
    int pendingFen,
    int availableFen,
    int frozenFen,
    int payingFen,
    int paidFen,
    int recoveryOutstandingFen,
    int withdrawableFen
) {
}
