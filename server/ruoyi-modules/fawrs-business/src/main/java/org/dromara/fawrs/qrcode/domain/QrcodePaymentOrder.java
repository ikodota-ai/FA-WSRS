package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("qrcode_payment_order")
public class QrcodePaymentOrder {

    public static final String STATUS_PROCESSING = "PROCESSING";
    public static final String STATUS_UNKNOWN = "UNKNOWN";
    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_FAILED = "FAILED";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long codeId;
    private Long cycleId;
    private String uniqueValue;
    private Long activityId;
    private Long bindId;
    private String userHash;
    @TableField("mch_billno")
    private String mchBillNo;
    private Integer amountFen;
    private Long prizeId;
    private String prizeName;
    private String channel;
    private String mchId;
    private String appid;
    private String transferMode;
    private String status;
    private String channelStatus;
    private String packageInfo;
    private Long customerId;
    private String authorizationId;
    private String channelOrderNo;
    private String failCode;
    private String failReason;
    private Integer queryCount;
    private LocalDateTime lastQueryTime;
    private LocalDateTime nextQueryTime;
    private LocalDateTime requestTime;
    private LocalDateTime successTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
