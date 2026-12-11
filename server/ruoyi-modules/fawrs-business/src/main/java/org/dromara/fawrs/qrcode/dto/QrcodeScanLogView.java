package org.dromara.fawrs.qrcode.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class QrcodeScanLogView {

    private Long id;
    private LocalDateTime time;
    private Long codeId;
    private String traceCode;
    private Long activityId;
    private String scene;
    private String result;
    private String reason;
    private String scannerType;
    private String scannerIdMasked;
    private String ip;
    private String userAgent;
    private Long merchantId;
    private String merchantName;
    private Long storeId;
    private String storeName;
}
