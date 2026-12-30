package org.dromara.fawrs.mall.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("warehouse_shipment_code")
public class WarehouseShipmentCode {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long shipmentId;
    private Long shipmentItemId;
    private Long orderId;
    private Long orderItemId;
    private Long codeId;
    private Long cycleId;
    private String uniqueValue;
    private String exceptionFlag;
    private LocalDateTime createTime;
}
