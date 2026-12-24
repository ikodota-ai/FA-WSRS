package org.dromara.fawrs.qrcode.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class QrcodePaymentView {

    private Long id;
    private String mchBillNo;
    private Long codeId;
    private String traceCode;
    private Long activityId;
    private String activityName;
    private Long bindId;
    private String externalUseridMasked;
    private Integer amountFen;
    private BigDecimal amountYuan;
    private Long prizeId;
    private String prizeName;
    private String channel;
    private String mchId;
    private String appid;
    private String transferMode;
    private String channelStatus;
    private Boolean packageInfoPresent;
    private String status;
    private String statusText;
    private String channelOrderNo;
    private String failCode;
    private String failReason;
    private Integer queryCount;
    private LocalDateTime lastQueryTime;
    private LocalDateTime nextQueryTime;
    private LocalDateTime requestTime;
    private LocalDateTime createTime;
    private LocalDateTime successTime;
    private Long merchantId;
    private String merchantName;
    private Long storeId;
    private String storeName;
}
