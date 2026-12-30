package org.dromara.fawrs.risk.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("qrcode_risk_alert")
public class QrcodeRiskAlert {
    public static final String TYPE_CODE = "CODE";
    public static final String TYPE_STAFF = "STAFF";
    public static final String TYPE_STORE = "STORE";
    public static final String STATUS_OPEN = "OPEN";
    public static final String STATUS_RELEASED = "RELEASED";
    public static final String ACTION_NOTIFY = "NOTIFY";
    public static final String ACTION_FREEZE_CODE_CLAIM = "FREEZE_CODE_CLAIM";
    public static final String ACTION_FREEZE_STAFF_COMMISSION = "FREEZE_STAFF_COMMISSION";
    public static final String ACTION_BLOCK_NEW_CLAIMS = "BLOCK_NEW_CLAIMS";
    public static final String CHANNEL_IN_APP = "IN_APP";
    public static final String CHANNEL_WECOM = "WECOM";
    public static final String CHANNEL_WECHAT_MP = "WECHAT_MP";
    public static final String CHANNEL_SMS = "SMS";
    public static final String CHANNEL_MP_SUBSCRIBE = "MP_SUBSCRIBE";
    public static final String CHANNEL_WECOM_BOT = "WECOM_BOT";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String type;
    private Long targetId;
    private String targetName;
    private String status;
    private String openKey;
    private Integer thresholdCount;
    private Integer triggerCount;
    private LocalDateTime windowStart;
    private String actions;
    private String notifyChannels;
    private LocalDateTime firstNotifyTime;
    private LocalDateTime lastNotifyTime;
    private LocalDateTime smsEscalatedTime;
    private LocalDateTime readTime;
    private LocalDateTime releaseTime;
    private String releaseReason;
    private String releaseSource;
    private Long releaseOperatorId;
    private String releaseOperatorName;
    private String releaseIp;
    private String releaseUserAgent;
    private String tokenHash;
    private LocalDateTime tokenExpireTime;
    private LocalDateTime tokenUsedTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
