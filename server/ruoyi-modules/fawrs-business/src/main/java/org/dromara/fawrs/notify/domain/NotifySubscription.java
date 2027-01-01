package org.dromara.fawrs.notify.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("notify_subscription")
public class NotifySubscription {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long receiverId;
    private String scene;
    private Boolean enabled;
    private String channels;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
