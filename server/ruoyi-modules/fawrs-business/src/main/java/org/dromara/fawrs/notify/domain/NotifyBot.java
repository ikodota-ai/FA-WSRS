package org.dromara.fawrs.notify.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("notify_bot")
public class NotifyBot {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String name;
    private String webhookCipher;
    @TableField(exist = false)
    private String webhook;
    @TableField(exist = false)
    private String webhookMasked;
    private String scenes;
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
