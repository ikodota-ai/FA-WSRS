package org.dromara.fawrs.sales.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 销售单
 */
@Data
@TableName("sale_order")
public class SaleOrder {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long storeId;
    private Long warehouseId;
    private Long merchantId;
    private String orderNo;
    /** 幂等键（客户端生成，租户内唯一） */
    private String requestId;
    private String externalOrderNo;
    private String externalMchId;
    private String externalPayloadHash;
    private Long importBatchId;
    private Long mallOrderId;
    private Long warehouseShipmentId;
    /** 状态：submitted已提交/partial_returned部分退货/voided已作废 */
    private String status;
    /** 来源：scan扫码/ocr */
    private String source;
    /** 业务渠道：STORE门店/WAREHOUSE仓库/MALL商城补报 */
    private String businessChannel;
    /** 上报方式：MANUAL/API */
    private String reportChannel;
    private String reportOperatorType;
    private Long reportOperatorId;
    private String reportOperatorName;
    private Integer totalQty;
    /** 已退总件数（退货/作废回落） */
    private Integer returnedQty;
    /** 总金额（吊牌价口径，2位小数） */
    private BigDecimal totalAmount;
    private LocalDate bizDate;
    private LocalDateTime externalSaleTime;
    private String erpSyncStatus;
    private String remark;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
