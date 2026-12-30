package org.dromara.fawrs.mall.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("mall_order")
public class MallOrder {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_PARTIAL = "PARTIAL_SHIPPED";
    public static final String STATUS_SHIPPED = "SHIPPED";
    public static final String STATUS_CLOSED = "CLOSED";
    public static final String STATUS_CANCELLED = "CANCELLED";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String externalMchId;
    private String externalOrderNo;
    private LocalDateTime externalSaleTime;
    private Long merchantId;
    private Long storeId;
    private Long salespersonId;
    private String salespersonName;
    private String status;
    private Long sourceBatchId;
    private String contentHash;
    private Integer version;
    private String closeReason;
    private String cancelReason;
    private Long createBy;
    private LocalDateTime createTime;
    private Long updateBy;
    private LocalDateTime updateTime;
    private LocalDateTime closedTime;

    public static String deriveStatus(int orderedQty, int shippedQty, boolean closed) {
        if (closed) {
            return STATUS_CLOSED;
        }
        if (shippedQty <= 0) {
            return STATUS_PENDING;
        }
        return shippedQty >= orderedQty ? STATUS_SHIPPED : STATUS_PARTIAL;
    }
}
