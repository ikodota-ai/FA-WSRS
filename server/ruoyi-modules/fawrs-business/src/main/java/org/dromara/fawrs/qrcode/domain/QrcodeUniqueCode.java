package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 活码唯一码（唯一值=条码+顺序号，全表唯一；状态机 0未上报/1已上报/2已领奖）
 */
@Data
@TableName("qrcode_unique_code")
public class QrcodeUniqueCode {

    /** 状态：未上报（初始；上报前可重复扫码） */
    public static final String STATUS_UNREPORTED = "0";
    /** 状态：已上报 */
    public static final String STATUS_REPORTED = "1";
    /** 状态：已领奖 */
    public static final String STATUS_CLAIMED = "2";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    /** 唯一值=条码+顺序号（全表唯一，防伪锚点） */
    private String uniqueValue;
    /** 商品条码 */
    private String barcode;
    private String itemCode;
    private Long itemSeqNum;
    private Integer itemSeqLen;
    private Long productId;
    private Long skuId;
    private Long batchItemId;
    /** 顺序号（数值，续排取 max+1） */
    private Long seqNum;
    /** 序号定长（超位自动扩位后的实际长度） */
    private Integer seqLen;
    /** 所属活动 */
    private Long activityId;
    /** 所属批次 */
    private Long batchId;
    /** 状态（0未上报/1已上报/2已领奖） */
    private String status;
    /** 最新销售周期id */
    private Long currentCycleId;
    /** 上报销售单号 */
    private String reportOrderNo;
    private Long reportMerchantId;
    private Long reportStoreId;
    private String reportOperatorType;
    private Long reportOperatorId;
    private String reportOperatorName;
    private Long claimSalespersonId;
    private String claimOwnerSource;
    private Long claimOwnerAssignedBy;
    private LocalDateTime claimOwnerAssignedTime;
    /** 上报时间 */
    private LocalDateTime reportTime;
    /** 领奖人标识（脱敏） */
    private String claimUser;
    /** 领奖金额（分） */
    private Integer claimAmount;
    /** 领奖时间 */
    private LocalDateTime claimTime;
    private String claimInflightNo;
    private Long claimBindId;
    private String returnFlag;
    private LocalDateTime returnTime;
    private String returnOrderNo;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
