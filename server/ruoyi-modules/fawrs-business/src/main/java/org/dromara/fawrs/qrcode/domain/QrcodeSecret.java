package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 企业活码 HMAC 密钥（AES 加密存储，不落明文；可轮换 version+1）
 */
@Data
@TableName("qrcode_secret")
public class QrcodeSecret {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    /** HMAC 密钥（AES 加密存储） */
    private String secretEnc;
    /** 密钥版本（轮换+1） */
    private Integer version;
    /** 状态（0正常/1停用） */
    private String status;
    private Long createBy;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
