package org.dromara.fawrs.mall.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("warehouse_shipment")
public class WarehouseShipment {

    public static final String TYPE_MALL_ORDER = "MALL_ORDER";
    public static final String TYPE_DIRECT_SALE = "DIRECT_SALE";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String shipmentNo;
    private Long warehouseId;
    private Long mallOrderId;
    private Long saleOrderId;
    private String shipType;
    private String requestId;
    private String operatorType;
    private Long operatorId;
    private String operatorName;
    private String status;
    private String remark;
    private LocalDateTime createTime;
    private LocalDateTime confirmTime;
}
