package org.dromara.fawrs.commission.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("staff_payout_event")
public class StaffPayoutEvent {
    public static final String PROCESS_RECEIVED = "RECEIVED";
    public static final String PROCESS_PROCESSED = "PROCESSED";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String eventId;
    private String payoutNo;
    private String eventType;
    private String channelStatus;
    private String processStatus;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
