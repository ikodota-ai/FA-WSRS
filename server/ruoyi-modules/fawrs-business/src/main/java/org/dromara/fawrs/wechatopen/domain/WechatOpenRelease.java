package org.dromara.fawrs.wechatopen.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 小程序代发布流水线（模板库→草稿→审核→发布状态跟踪）
 */
@Data
@TableName("wechat_open_release")
public class WechatOpenRelease {

    /** 状态：草稿 */
    public static final String STATUS_DRAFT = "draft";
    /** 状态：审核中 */
    public static final String STATUS_AUDITING = "auditing";
    /** 状态：已驳回 */
    public static final String STATUS_REJECTED = "rejected";
    /** 状态：已发布 */
    public static final String STATUS_RELEASED = "released";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String templateId;
    private String draftId;
    private String version;
    private String status;
    /** 渲染后的 ext.json */
    private String extJson;
    private String auditId;
    private String rejectReason;
    private LocalDateTime releaseTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
