package org.dromara.fawrs.sales.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
public class AfterSaleOrderView {

    private Long id;
    private Long orderId;
    private String returnNo;
    private String orderNo;
    private Long merchantId;
    private String merchantName;
    private Long storeId;
    private String storeName;
    private String businessChannel;
    private String operatorName;
    private String type;
    private Integer totalQty;
    private BigDecimal totalAmount;
    private String reason;
    private LocalDateTime createTime;
    private Integer codeCount;
    private Boolean legacyQuantity;
    private List<AfterSaleCodeView> codes;
}
