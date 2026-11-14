package org.dromara.fawrs.billing.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 租户计费账户（件数余额；每租户一户）
 */
@Data
@TableName("tenant_account")
public class TenantAccount {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    /** 件数余额 */
    private Integer balance;
    /** 乐观锁版本号 */
    private Integer version;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
