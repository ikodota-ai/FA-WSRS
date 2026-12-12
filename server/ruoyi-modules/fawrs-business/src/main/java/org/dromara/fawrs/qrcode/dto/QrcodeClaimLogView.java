package org.dromara.fawrs.qrcode.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class QrcodeClaimLogView {

    private Long id;
    private LocalDateTime time;
    private Long codeId;
    private String traceCode;
    private Long activityId;
    private String activityName;
    private String externalUseridMasked;
    private Integer amountFen;
    private BigDecimal amountYuan;
    private Long prizeId;
    private String prizeName;
    private String channel;
    private String channelOrderNo;
    private String status;
    private String statusText;
    private String failReason;
    private Long merchantId;
    private String merchantName;
    private Long storeId;
    private String storeName;
}
