package org.dromara.fawrs.mall.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("warehouse_shipment_item")
public class WarehouseShipmentItem {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long shipmentId;
    private Long mallOrderItemId;
    private Long skuId;
    private String barcode;
    private String productCode;
    private String productName;
    private String colorName;
    private String sizeName;
    private Integer qty;
    private Integer exceptionQty;
}
