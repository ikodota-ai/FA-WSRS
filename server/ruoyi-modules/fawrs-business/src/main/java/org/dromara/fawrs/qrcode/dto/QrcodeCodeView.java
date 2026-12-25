package org.dromara.fawrs.qrcode.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class QrcodeCodeView {

    private Long id;
    private String traceCode;
    private String itemCode;
    private String barcode;
    private Long productId;
    private Long skuId;
    private String brand;
    private String productCode;
    private String productName;
    private String colorName;
    private String sizeName;
    private BigDecimal retailPrice;
    private Long activityId;
    private String activityName;
    private Long batchId;
    private String batchName;
    private String status;
    private String displayStatus;
    private String displayStatusText;
    private Long merchantId;
    private String merchantName;
    private Long storeId;
    private String storeName;
    private String reportOrderNo;
    private LocalDateTime reportTime;
    private String reportOperatorName;
    private Long claimSalespersonId;
    private String claimSalespersonName;
    private String claimOwnerSource;
    private LocalDateTime claimOwnerAssignedTime;
    private String returnFlag;
    private LocalDateTime returnTime;
    private String returnOrderNo;
    private Integer claimAmount;
    private LocalDateTime claimTime;
    private String channelOrderNo;
    private LocalDateTime createTime;
}
