package org.dromara.fawrs.subscription.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("tenant_renewal_record")
public class TenantRenewalRecord {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String changeType;
    private Long planId;
    private String orderNo;
    private Integer months;
    private LocalDateTime previousExpireTime;
    private LocalDateTime newExpireTime;
    private Integer amountFen;
    private String payChannel;
    private Long operatorId;
    private String operatorName;
    private String remark;
    private LocalDateTime createTime;
}
