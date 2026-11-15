package org.dromara.fawrs.org.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 商家/客户（批发商下游，可有多个门店；商家账号可登录）
 */
@Data
@TableName("merchant")
public class Merchant {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String code;
    private String username;
    private String name;
    private String contact;
    private String phone;
    private String password;
    private Integer failedAttempts;
    private LocalDateTime lockedUntil;
    /** 状态（0正常 1停用） */
    private String status;
    private String remark;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
