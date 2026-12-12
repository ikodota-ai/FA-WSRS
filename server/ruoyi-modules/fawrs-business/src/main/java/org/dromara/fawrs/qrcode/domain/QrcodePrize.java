package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("qrcode_prize")
public class QrcodePrize {

    public static final String AMOUNT_FIXED = "fixed";
    public static final String AMOUNT_RANDOM = "random";
    public static final String FALLBACK_YES = "1";
    public static final String FALLBACK_NO = "0";
    public static final String STATUS_ENABLED = "0";
    public static final String STATUS_DISABLED = "1";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long activityId;
    private String name;
    private String amountType;
    private Integer amountFen;
    private Integer minFen;
    private Integer maxFen;
    private Integer probabilityBp;
    private Integer totalQty;
    private Integer occupiedQty;
    private String isFallback;
    private String status;
    private Integer sortNo;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    @TableField(exist = false)
    private Integer remainingQty;
    @TableField(exist = false)
    private Integer successQty;
    @TableField(exist = false)
    private Integer pendingQty;
    @TableField(exist = false)
    private Integer failedQty;
}
