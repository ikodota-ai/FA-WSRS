package org.dromara.fawrs.qrcode.dto;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

@Data
public class QrcodeClaimQuery {

    private Long activityId;
    private Long codeId;
    private String status;
    private String channel;
    private String keyword;
    private Long merchantId;
    private Long storeId;

    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;

    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;
}
