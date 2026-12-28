package org.dromara.fawrs.commission.dto;

import java.time.LocalDateTime;
import java.util.List;

public record CommissionPayoutBody(
    Long salespersonId,
    List<Long> commissionIds,
    String channel,
    String requestNo,
    String transactionNo,
    String voucherUrl,
    String remark,
    LocalDateTime paidTime
) {
}
