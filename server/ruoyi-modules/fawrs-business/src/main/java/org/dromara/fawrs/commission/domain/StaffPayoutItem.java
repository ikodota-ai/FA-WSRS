package org.dromara.fawrs.commission.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("staff_payout_item")
public class StaffPayoutItem {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long payoutId;
    private Long commissionId;
    private Integer amountFen;
    private LocalDateTime createTime;
}
