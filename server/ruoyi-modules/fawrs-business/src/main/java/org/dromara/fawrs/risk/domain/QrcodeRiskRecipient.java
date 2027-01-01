package org.dromara.fawrs.risk.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("notify_receiver")
public class QrcodeRiskRecipient {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String ownerScope;
    private Long ownerId;
    private String principalType;
    private Long principalId;
    private String name;
    private String phone;
    private String mpOpenid;
    private String wecomUserid;
    private String channels;
    private String scenes;
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
