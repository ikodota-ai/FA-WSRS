package org.dromara.fawrs.sales.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 销售明细（快照：商品资料变更不影响历史单）
 */
@Data
@TableName("sale_order_item")
public class SaleOrderItem {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long orderId;
    private Long skuId;
    private String barcode;
    private String productCode;
    private String productName;
    private String colorName;
    private String sizeName;
    private Integer qty;
    private Integer returnedQty;
    /** 吊牌价快照 */
    private BigDecimal unitPrice;
    /** 金额 = qty × unitPrice（2位小数） */
    private BigDecimal amount;
}
