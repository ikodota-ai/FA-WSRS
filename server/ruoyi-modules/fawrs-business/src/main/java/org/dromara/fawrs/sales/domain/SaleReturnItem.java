package org.dromara.fawrs.sales.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 退货明细（快照）
 */
@Data
@TableName("sale_return_item")
public class SaleReturnItem {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long returnId;
    private Long orderItemId;
    private Long skuId;
    private String barcode;
    private String productCode;
    private String productName;
    private String colorName;
    private String sizeName;
    private Integer qty;
    private BigDecimal amount;
}
