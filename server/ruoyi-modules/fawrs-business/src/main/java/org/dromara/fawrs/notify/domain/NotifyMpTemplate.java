package org.dromara.fawrs.notify.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("notify_mp_template")
public class NotifyMpTemplate {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String scene;
    private String templateId;
    private String page;
    private String titleKey;
    private String contentKey;
    private String timeKey;
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
