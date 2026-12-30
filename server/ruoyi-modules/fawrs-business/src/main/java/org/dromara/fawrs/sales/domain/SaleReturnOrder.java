package org.dromara.fawrs.sales.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 退货单（partial 部分退 / void 整单作废）
 */
@Data
@TableName("sale_return_order")
public class SaleReturnOrder {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long orderId;
    private String returnNo;
    private String requestId;
    /** 类型：partial部分退/void整单作废 */
    private String type;
    private Integer totalQty;
    private BigDecimal totalAmount;
    private String reason;
    private String operatorType;
    private Long operatorId;
    private String operatorName;
    private String erpSyncStatus;
    private LocalDateTime createTime;
}
