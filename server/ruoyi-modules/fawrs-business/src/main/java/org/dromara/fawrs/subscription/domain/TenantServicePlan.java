package org.dromara.fawrs.subscription.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("tenant_service_plan")
public class TenantServicePlan {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private Integer months;
    private BigDecimal price;
    private Integer sort;
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
