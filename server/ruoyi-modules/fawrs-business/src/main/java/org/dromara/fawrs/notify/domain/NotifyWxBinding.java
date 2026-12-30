package org.dromara.fawrs.notify.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("notify_wx_binding")
public class NotifyWxBinding {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String principalType;
    private Long principalId;
    private String appid;
    private String openidCipher;
    private String openidHash;
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
