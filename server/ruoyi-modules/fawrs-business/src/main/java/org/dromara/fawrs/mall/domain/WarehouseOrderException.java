package org.dromara.fawrs.mall.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("warehouse_order_exception")
public class WarehouseOrderException {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long orderId;
    private Long shipmentId;
    private Long codeId;
    private String exceptionType;
    private Long expectedSkuId;
    private Long actualSkuId;
    private String reason;
    private Long operatorId;
    private String operatorName;
    private LocalDateTime createTime;
}
