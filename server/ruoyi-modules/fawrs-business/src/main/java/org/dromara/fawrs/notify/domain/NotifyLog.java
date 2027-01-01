package org.dromara.fawrs.notify.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 通知发送日志（失败可重发；租户隔离）
 */
@Data
@TableName("notify_log")
public class NotifyLog {

    public static final String STATUS_SUCCESS = "0";
    public static final String STATUS_FAIL = "1";

    /** 场景：余额不足 */
    public static final String SCENE_LOW_BALANCE = "low_balance";
    /** 场景：充值成功 */
    public static final String SCENE_RECHARGE_SUCCESS = "recharge_success";
    /** 场景：欠费提醒 */
    public static final String SCENE_ARREARS = "arrears";

    /** 通道：公众号模板消息 */
    public static final String CHANNEL_WECHAT_MP = "wechat_mp";
    /** 通道：阿里云短信 */
    public static final String CHANNEL_ALIYUN_SMS = "aliyun_sms";
    public static final String CHANNEL_IN_APP = "IN_APP";
    public static final String CHANNEL_WECOM = "WECOM";
    public static final String CHANNEL_WECOM_BOT = "WECOM_BOT";
    public static final String CHANNEL_SMS = "SMS";
    public static final String CHANNEL_MP_SUBSCRIBE = "MP_SUBSCRIBE";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String batchNo;
    private String dedupeKey;
    private String tenantId;
    private String scene;
    private String channel;
    /** 触达对象（openid/手机号） */
    private String target;
    private String principalType;
    private Long principalId;
    private String recipientName;
    private String title;
    private String content;
    private String bizType;
    private String bizId;
    private String link;
    private LocalDateTime readTime;
    private String templateCode;
    /** 模板变量 JSON */
    private String params;
    /** 状态（0成功 1失败） */
    private String status;
    private String error;
    private Integer retryCount;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
