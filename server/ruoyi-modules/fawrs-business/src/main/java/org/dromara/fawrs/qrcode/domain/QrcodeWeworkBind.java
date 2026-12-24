package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 活码企微绑定（顾客添加企业微信回调留痕：唯一码 ↔ external_userid）
 */
@Data
@TableName("qrcode_wework_bind")
public class QrcodeWeworkBind {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long intentId;
    private Long customerId;
    private String tenantId;
    private Long codeId;
    /** 唯一值（冗余便于排查） */
    private String uniqueValue;
    /** 企微外部联系人id */
    private String externalUserid;
    private String externalUseridHash;
    private String bindSource;
    private String verified;
    private String contactUserid;
    private String openidEnc;
    private String openidError;
    private LocalDateTime createTime;
    private LocalDateTime lastSeenTime;
}
