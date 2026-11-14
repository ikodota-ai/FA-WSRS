package org.dromara.fawrs.sales.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 销售单-活码关联（提交销售整单唯一码翻「已上报」时落行；
 * 取消/作废/退货回滚后行保留作历史，同一码可随新单再上报各留一行）
 */
@Data
@TableName("sale_order_qrcode")
public class SaleOrderQrcode {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long orderId;
    private Long itemId;
    private Long codeId;
    /** 唯一值（冗余便于排查） */
    private String uniqueValue;
    private LocalDateTime createTime;
}
