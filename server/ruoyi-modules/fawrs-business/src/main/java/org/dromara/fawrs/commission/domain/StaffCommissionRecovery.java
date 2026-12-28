package org.dromara.fawrs.commission.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("staff_commission_recovery")
public class StaffCommissionRecovery {
    public static final String STATUS_OPEN = "OPEN";
    public static final String STATUS_PARTIAL = "PARTIAL";
    public static final String STATUS_SETTLED = "SETTLED";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long commissionId;
    private Long cycleId;
    private Long salespersonId;
    private Long returnId;
    private Integer amountFen;
    private Integer recoveredFen;
    private Integer outstandingFen;
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    @TableField(exist = false)
    private String salespersonName;
}
