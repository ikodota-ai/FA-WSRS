package org.dromara.fawrs.masterdata.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 商品SKU（色码）
 */
@Data
@TableName("product_sku")
public class ProductSku {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long productId;
    private String colorCode;
    private String colorName;
    private String sizeCode;
    private String sizeName;
    private String skuCode;
    /** 状态（0正常 1停用） */
    private String status;
    private LocalDateTime createTime;
}
