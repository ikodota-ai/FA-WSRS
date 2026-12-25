package org.dromara.fawrs.qrcode.service;

import org.dromara.fawrs.org.domain.Salesperson;

public record StaffCheckResult(boolean passed, String result, String reason,
                               Salesperson staff) {
}
