package org.dromara.fawrs.qrcode.dto;

import java.time.LocalDateTime;

public record QrcodeTimelineEvent(LocalDateTime time, String event, String title, String detail) {
}
