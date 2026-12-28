package org.dromara.fawrs.risk.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("qrcode_risk_recipient")
public class QrcodeRiskRecipient {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String name;
    private String phone;
    private String mpOpenid;
    private String wecomUserid;
    private String channels;
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
