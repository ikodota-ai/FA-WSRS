package org.dromara.fawrs.screen;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record ScreenEventView(
    String eventKey,
    String eventType,
    String channel,
    String direction,
    String orderNo,
    String returnNo,
    String externalOrderNo,
    Long orderId,
    String orgName,
    Long warehouseId,
    String warehouseName,
    String operatorName,
    String productSummary,
    int qty,
    BigDecimal totalAmount,
    LocalDateTime createTime
) {
}
