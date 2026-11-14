package org.dromara.fawrs.notify.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 租户通知接收人（平台配置，租户查看；无记录时回退 sys_tenant.contact_phone）
 */
@Data
@TableName("tenant_notify")
public class TenantNotify {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    /** 公众号接收 openid */
    private String notifyOpenid;
    /** 短信接收手机号 */
    private String notifyPhone;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
