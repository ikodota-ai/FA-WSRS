package org.dromara.fawrs.scope.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 平台子账号-企业数据范围授权
 */
@Data
@TableName("user_tenant_scope")
public class UserTenantScope {
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 行属主（平台=000000） */
    private String tenantId;
    private Long userId;
    /** 授权管理的企业租户id */
    private String scopedTenantId;
    private Long createBy;
    private LocalDateTime createTime;
}
