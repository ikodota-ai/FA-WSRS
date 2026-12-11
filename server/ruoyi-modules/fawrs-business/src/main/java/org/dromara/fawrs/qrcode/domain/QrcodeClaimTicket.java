package org.dromara.fawrs.qrcode.domain;

import java.time.LocalDateTime;

public record QrcodeClaimTicket(String token, Long bindId, Long codeId, LocalDateTime expiresAt) {
}
