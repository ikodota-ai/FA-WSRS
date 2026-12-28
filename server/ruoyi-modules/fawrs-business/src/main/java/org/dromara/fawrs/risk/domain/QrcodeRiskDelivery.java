package org.dromara.fawrs.risk.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("qrcode_risk_delivery")
public class QrcodeRiskDelivery {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long alertId;
    private Long recipientId;
    private String channel;
    private String target;
    private String status;
    private String error;
    private String escalation;
    private LocalDateTime createTime;
}
