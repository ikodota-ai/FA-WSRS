package org.dromara.fawrs.qrcode.dto;

import java.time.LocalDateTime;

public record CustomerPrizeView(Long codeId, String traceCode, String productName,
                                String colorName, String sizeName, String displayStatus,
                                String statusText, Integer claimAmountFen,
                                LocalDateTime claimTime, LocalDateTime returnTime,
                                boolean winnerCurrentCustomer, boolean claimable, String detailUrl) {
}
