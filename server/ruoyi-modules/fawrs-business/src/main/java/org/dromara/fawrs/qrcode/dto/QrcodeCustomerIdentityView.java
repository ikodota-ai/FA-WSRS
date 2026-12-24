package org.dromara.fawrs.qrcode.dto;

import java.time.LocalDateTime;

public record QrcodeCustomerIdentityView(String externalUserid, String nickname, String remark,
                                          String contactUserid, String relationStatus,
                                          LocalDateTime lastSeenTime, boolean identitySaved,
                                          String message) {
}
