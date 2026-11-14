package org.dromara.fawrs.billing.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 充值档位（买 X 件送 Y 件；平台统一维护）
 */
@Data
@TableName("recharge_package")
public class RechargePackage {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    /** 购买件数 */
    private Integer buyQty;
    /** 赠送件数 */
    private Integer giftQty;
    /** 售价（元） */
    private BigDecimal price;
    private Integer sort;
    /** 状态（0上架/1下架） */
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
