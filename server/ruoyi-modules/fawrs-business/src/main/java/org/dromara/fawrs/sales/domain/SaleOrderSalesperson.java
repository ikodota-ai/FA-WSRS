package org.dromara.fawrs.sales.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 销售单-店员（多对多；姓名快照）
 */
@Data
@TableName("sale_order_salesperson")
public class SaleOrderSalesperson {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long orderId;
    private Long salespersonId;
    private String salespersonName;
}
