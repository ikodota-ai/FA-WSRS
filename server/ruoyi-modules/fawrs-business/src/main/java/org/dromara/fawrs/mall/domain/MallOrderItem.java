package org.dromara.fawrs.mall.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("mall_order_item")
public class MallOrderItem {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long orderId;
    private Integer sourceRowNo;
    private Long skuId;
    private String barcode;
    private String productCode;
    private String productName;
    private String colorName;
    private String sizeName;
    private BigDecimal unitPrice;
    private Integer orderedQty;
    private Integer shippedQty;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
