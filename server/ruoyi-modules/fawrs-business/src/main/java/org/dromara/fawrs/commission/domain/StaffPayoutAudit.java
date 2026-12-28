package org.dromara.fawrs.commission.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("staff_payout_audit")
public class StaffPayoutAudit {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long payoutId;
    private String action;
    private String detail;
    private Long operatorId;
    private String operatorName;
    private LocalDateTime createTime;
}
