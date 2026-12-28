package org.dromara.fawrs.risk.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("qrcode_risk_action")
public class QrcodeRiskAction {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long alertId;
    private Long eventId;
    private String action;
    private String detail;
    private String operatorType;
    private Long operatorId;
    private String operatorName;
    private String ip;
    private String userAgent;
    private LocalDateTime createTime;
}
