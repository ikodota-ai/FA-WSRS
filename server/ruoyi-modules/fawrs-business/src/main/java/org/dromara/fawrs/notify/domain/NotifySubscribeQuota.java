package org.dromara.fawrs.notify.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("notify_subscribe_quota")
public class NotifySubscribeQuota {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long bindingId;
    private String scene;
    private String templateId;
    private Integer remaining;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
