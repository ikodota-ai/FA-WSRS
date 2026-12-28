package org.dromara.fawrs.sales.dto;

import cn.idev.excel.annotation.ExcelIgnoreUnannotated;
import cn.idev.excel.annotation.ExcelProperty;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@ExcelIgnoreUnannotated
public class AfterSaleCodeView {

    private Long returnId;
    private Long returnItemId;
    private Long orderId;
    private Long orderItemId;
    private Long codeId;
    private Long cycleId;

    @ExcelProperty("退货数量")
    private Integer qty;

    @ExcelProperty("溯源码")
    private String uniqueValue;

    @ExcelProperty("原退货单号")
    private String returnNo;

    @ExcelProperty("原销售单号")
    private String orderNo;

    @ExcelProperty("商家")
    private String merchantName;

    @ExcelProperty("门店")
    private String storeName;

    @ExcelProperty("货号")
    private String productCode;

    @ExcelProperty("品名")
    private String productName;

    @ExcelProperty("颜色")
    private String colorName;

    @ExcelProperty("尺码")
    private String sizeName;

    private Integer cycleNo;
    private Long reportSalespersonId;

    @ExcelProperty("上报店员")
    private String reportSalespersonName;

    @ExcelProperty("周期状态")
    private String cycleStatus;

    @ExcelProperty("奖励结果")
    private String rewardOutcome;

    @ExcelProperty("支付状态")
    private String paymentStatus;

    @ExcelProperty("支付商户单号")
    private String paymentOrderNo;
    private LocalDateTime reportTime;
    private LocalDateTime paymentSuccessTime;
    private Boolean reactivatable;

    @ExcelProperty("退货时间")
    private LocalDateTime returnTime;

    @ExcelProperty("历史数量退货")
    private Boolean legacyQuantity;
}
