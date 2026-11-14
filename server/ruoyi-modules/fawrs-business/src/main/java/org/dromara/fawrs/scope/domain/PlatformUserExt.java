package org.dromara.fawrs.scope.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 平台子账号扩展（开户配额）
 */
@Data
@TableName("platform_user_ext")
public class PlatformUserExt {
    @TableId
    private Long userId;
    /** 行属主（平台=000000） */
    private String tenantId;
    /** 开户配额（名下企业数上限；-1 不限） */
    private Integer tenantQuota;
    private Long createBy;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
