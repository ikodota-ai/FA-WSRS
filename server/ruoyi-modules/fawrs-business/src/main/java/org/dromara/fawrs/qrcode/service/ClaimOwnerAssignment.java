package org.dromara.fawrs.qrcode.service;

import java.time.LocalDateTime;

/** 上报时写入溯源码的领奖归属快照。 */
public record ClaimOwnerAssignment(Long salespersonId, String source,
                                   Long assignedBy, LocalDateTime assignedTime) {
}
