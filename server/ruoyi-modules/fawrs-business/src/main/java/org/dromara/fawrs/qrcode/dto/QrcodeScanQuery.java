package org.dromara.fawrs.qrcode.dto;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

@Data
public class QrcodeScanQuery {

    private Long activityId;
    private Long codeId;
    private String scene;
    private String result;
    private String keyword;
    private Long merchantId;
    private Long storeId;

    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;

    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;
}
