package org.dromara.fawrs.commission.dto;

import cn.idev.excel.annotation.ExcelIgnoreUnannotated;
import cn.idev.excel.annotation.ExcelProperty;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@ExcelIgnoreUnannotated
public class CommissionExportView {
    @ExcelProperty("销售单号")
    private String orderNo;
    @ExcelProperty("溯源码")
    private String uniqueValue;
    @ExcelProperty("店员")
    private String salespersonName;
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
    @ExcelProperty("条码")
    private String barcode;
    @ExcelProperty("吊牌价")
    private String tagPrice;
    @ExcelProperty("佣金比例(%)")
    private String rate;
    @ExcelProperty("佣金(元)")
    private String amountYuan;
    @ExcelProperty("已抵扣(元)")
    private String deductedYuan;
    @ExcelProperty("状态")
    private String status;
    @ExcelProperty("预计结算时间")
    private LocalDateTime expectedSettleTime;
    @ExcelProperty("付款时间")
    private LocalDateTime paidTime;
    @ExcelProperty("退货时间")
    private LocalDateTime returnTime;
    @ExcelProperty("创建时间")
    private LocalDateTime createTime;
}
