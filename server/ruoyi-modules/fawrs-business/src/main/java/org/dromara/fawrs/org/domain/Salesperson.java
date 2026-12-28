package org.dromara.fawrs.org.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 店员/营业员（停用式软删；设置密码后可登录店员端）
 */
@Data
@TableName("salesperson")
public class Salesperson {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long storeId;
    private String name;
    /** 企业微信成员 userid（当前员工客户联系校验） */
    private String wecomUserid;
    /** 第三方商城分销员ID */
    private String mallDistributionId;
    /** 员工“联系我”二维码兜底图片 */
    private String wecomQrUrl;
    /** 店员密码(bcrypt，空=不可登录) */
    private String password;
    /** 是否默认店员（0否 1是） */
    private String isDefault;
    private Integer failedAttempts;
    private LocalDateTime lockedUntil;
    /** 状态（0正常 1停用） */
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
