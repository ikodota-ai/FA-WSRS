package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 活码领取记录（success_uk 应用层防重键：成功=唯一值，失败=F+随机串 → 同码成功态仅一条）
 */
@Data
@TableName("qrcode_claim_log")
public class QrcodeClaimLog {

    /** 状态：成功 */
    public static final String STATUS_SUCCESS = "0";
    /** 状态：失败 */
    public static final String STATUS_FAIL = "1";
    /** 通道：企业微信红包 */
    public static final String CHANNEL_WEWORK_REDPACK = "wework_redpack";
    /** 通道：微信支付商家转账到零钱 */
    public static final String CHANNEL_WX_TRANSFER = "wx_transfer";
    /** 通道：Mock */
    public static final String CHANNEL_MOCK = "mock";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    /** 唯一码id */
    private Long codeId;
    /** 销售周期id */
    private Long cycleId;
    private Long bindId;
    private Long customerId;
    private String externalUseridHash;
    private Long claimSalespersonId;
    private String wecomStaffResult;
    /** 唯一值 */
    private String uniqueValue;
    /** 所属活动 */
    private Long activityId;
    /** 企微 external_userid（脱敏） */
    private String externalUserid;
    /** 金额（分） */
    private Integer amountFen;
    private Long prizeId;
    private String prizeName;
    /** 发放通道（wework_redpack/wx_transfer/mock） */
    private String channel;
    /** 通道单号 */
    private String channelOrderNo;
    /** 状态（0成功/1失败） */
    private String status;
    /** 失败原因 */
    private String failReason;
    /** 成功防重键（成功=唯一值；失败=F+随机串） */
    private String successUk;
    private LocalDateTime createTime;
}
