package org.dromara.fawrs.commission.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("staff_payout_order")
public class StaffPayoutOrder {
    public static final String STATUS_CREATED = "CREATED";
    public static final String STATUS_PROCESSING = "PROCESSING";
    public static final String STATUS_UNKNOWN = "UNKNOWN";
    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_FAILED = "FAILED";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String payoutNo;
    private String requestNo;
    private Long salespersonId;
    private String salespersonName;
    private String channel;
    private Integer amountFen;
    private String status;
    private Long receiveBindingId;
    private String appid;
    private String mchId;
    private String channelOrderNo;
    private String failCode;
    private String failReason;
    private Integer queryCount;
    private LocalDateTime lastQueryTime;
    private LocalDateTime nextQueryTime;
    private LocalDateTime requestTime;
    private LocalDateTime successTime;
    private String transactionNo;
    private String voucherUrl;
    private Long operatorId;
    private String operatorName;
    private String remark;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    public boolean inflight() {
        return STATUS_PROCESSING.equals(status) || STATUS_UNKNOWN.equals(status);
    }
}
