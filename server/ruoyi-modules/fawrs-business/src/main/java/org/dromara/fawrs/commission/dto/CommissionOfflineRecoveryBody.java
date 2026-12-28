package org.dromara.fawrs.commission.dto;

public record CommissionOfflineRecoveryBody(
    Integer amountFen,
    String requestNo,
    String transactionNo,
    String voucherUrl,
    String remark
) {
}
