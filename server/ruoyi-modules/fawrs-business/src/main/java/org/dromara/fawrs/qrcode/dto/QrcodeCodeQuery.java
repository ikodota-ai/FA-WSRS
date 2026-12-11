package org.dromara.fawrs.qrcode.dto;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

@Data
public class QrcodeCodeQuery {

    private Long activityId;
    private Long batchId;
    private String codeKind;
    private String keyword;
    private String status;
    private Long merchantId;
    private Long storeId;

    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;

    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;
}
