package org.dromara.fawrs.masterdata.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 商品（款/货号）
 */
@Data
@TableName("product")
public class Product {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    /** 货号 */
    private String code;
    /** 款名 */
    private String name;
    private String category;
    private String subcategory;
    private String brand;
    private String year;
    private String season;
    private String series;
    private String wave;
    private String gender;
    private String fabric;
    private String supplier;
    /** 吊牌价 */
    private BigDecimal retailPrice;
    /** 来源(manual手工/ocr/erp) */
    private String source;
    /** 状态（0正常 1停用） */
    private String status;
    private String remark;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
