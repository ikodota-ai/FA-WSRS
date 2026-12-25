package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 企业微信顾客稳定身份（租户 + external_userid_hash）。
 */
@Data
@TableName("qrcode_wework_customer")
public class QrcodeWeworkCustomer {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String externalUserid;
    private String externalUseridHash;
    private String unionidEnc;
    private String unionidHash;
    private String unionidAppid;
    private LocalDateTime unionidFetchTime;
    private String openidEnc;
    private String openidError;
    private String nickname;
    private String remark;
    private String contactUserid;
    private String relationStatus;
    private LocalDateTime firstBindTime;
    private LocalDateTime lastSeenTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
