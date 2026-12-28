package org.dromara.fawrs.commission.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("staff_commission_record")
public class StaffCommissionRecord {
    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_AVAILABLE = "AVAILABLE";
    public static final String STATUS_FROZEN = "FROZEN";
    public static final String STATUS_PAYING = "PAYING";
    public static final String STATUS_PAID = "PAID";
    public static final String STATUS_CANCELLED = "CANCELLED";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long cycleId;
    private Long codeId;
    private String uniqueValue;
    private Long orderId;
    private Long orderItemId;
    private String orderNo;
    private Long returnId;
    private LocalDateTime returnTime;
    private Long salespersonId;
    private String salespersonName;
    private Long merchantId;
    private String merchantName;
    private Long storeId;
    private String storeName;
    private String productCode;
    private String productName;
    private String colorName;
    private String sizeName;
    private String barcode;
    private BigDecimal tagPrice;
    private BigDecimal rate;
    private Integer amountFen;
    private Integer deductedFen;
    private String status;
    private LocalDateTime expectedSettleTime;
    private LocalDateTime availableTime;
    private String statusReason;
    private Long payoutOrderId;
    private LocalDateTime paidTime;
    private LocalDateTime cancelTime;
    private String cancelReason;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    public int remainingFen() {
        int amount = amountFen == null ? 0 : amountFen;
        int deducted = deductedFen == null ? 0 : deductedFen;
        return Math.max(0, amount - deducted);
    }
}
