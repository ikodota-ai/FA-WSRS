package org.dromara.fawrs.notify.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("notify_scene_policy")
public class NotifyScenePolicy {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String scene;
    private Boolean enabled;
    private String allowedChannels;
    private String digestTime;
    private Integer smsMonthlyLimit;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
