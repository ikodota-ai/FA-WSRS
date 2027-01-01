package org.dromara.fawrs.billing.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 租户计费参数（平台代管，覆盖平台默认值；提醒阈值租户可在平台范围内自调）
 */
@Data
@TableName("tenant_billing_config")
public class TenantBillingConfig {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    /** 单价（元/件，展示用） */
    private BigDecimal pricePerItem;
    /** 欠费额度（件） */
    private Integer overdraftLimit;
    /** 欠费拦截开关（0只提醒不中断/1暂停上报） */
    private String blockOnOverdraft;
    /** 余额提醒阈值（件） */
    private Integer alertThreshold;
    /** ITEM按件 / PERIOD包年包月 / NONE不计费 */
    private String billingMode;
    /** 是否已使用过自动试用 */
    private String trialUsed;
    private LocalDateTime trialStartTime;
    private LocalDateTime trialEndTime;
    /** EXPIRED到期自动停用 / MANUAL人工停用 / null正常 */
    private String disabledReason;
    /** 关联厂家id（有厂家时由厂家代付） */
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
