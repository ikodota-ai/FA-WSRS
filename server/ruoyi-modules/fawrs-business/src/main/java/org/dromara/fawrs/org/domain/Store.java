package org.dromara.fawrs.org.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 门店（报销售主体；门店账号登录）
 */
@Data
@TableName("store")
public class Store {
    public static final String ORG_STORE = "STORE";
    public static final String ORG_WAREHOUSE = "WAREHOUSE";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long merchantId;
    /** 组织类型：STORE门店 / WAREHOUSE企业仓库 */
    private String orgType;
    private String code;
    private String name;
    private String contactName;
    private String contactPhone;
    private String province;
    private String city;
    private String district;
    private String address;
    private BigDecimal lng;
    private BigDecimal lat;
    private String password;
    /** 店长账号上报时的默认领奖归属店员 */
    private Long accountSalespersonId;
    private Integer failedAttempts;
    private LocalDateTime lockedUntil;
    /** 状态（0正常 1停用） */
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
