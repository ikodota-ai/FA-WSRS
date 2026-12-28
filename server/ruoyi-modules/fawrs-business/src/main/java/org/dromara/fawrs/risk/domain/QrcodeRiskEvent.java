package org.dromara.fawrs.risk.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("qrcode_risk_event")
public class QrcodeRiskEvent {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long codeId;
    private Long cycleId;
    private String uniqueValue;
    private Long staffId;
    private String staffName;
    private Long merchantId;
    private String merchantName;
    private Long storeId;
    private String storeName;
    private Long orderId;
    private String orderNo;
    private Long returnId;
    private String returnNo;
    private Long paymentId;
    private Integer rewardAmountFen;
    private LocalDateTime occurredTime;
    private Long codeAlertId;
    private Long staffAlertId;
    private Long storeAlertId;
    private LocalDateTime createTime;
}
