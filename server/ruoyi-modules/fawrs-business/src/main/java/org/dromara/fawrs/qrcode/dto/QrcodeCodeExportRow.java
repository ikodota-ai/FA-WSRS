package org.dromara.fawrs.qrcode.dto;

import cn.idev.excel.annotation.ExcelIgnoreUnannotated;
import cn.idev.excel.annotation.ExcelProperty;
import lombok.Data;

@Data
@ExcelIgnoreUnannotated
public class QrcodeCodeExportRow {

    @ExcelProperty("溯源码")
    private String traceCode;

    @ExcelProperty("单件码")
    private String itemCode;

    @ExcelProperty("厂家条码")
    private String barcode;

    @ExcelProperty("SKU")
    private String sku;

    @ExcelProperty("批次")
    private String batchName;

    @ExcelProperty("状态")
    private String status;

    @ExcelProperty("展示状态")
    private String displayStatus;

    @ExcelProperty("商家")
    private String merchantName;

    @ExcelProperty("门店")
    private String storeName;

    @ExcelProperty("上报单号")
    private String reportOrderNo;

    @ExcelProperty("上报时间")
    private String reportTime;

    @ExcelProperty("上报操作人")
    private String reportOperatorName;

    @ExcelProperty("退货标记")
    private String returnFlag;

    @ExcelProperty("退货时间")
    private String returnTime;

    @ExcelProperty("退货/作废单号")
    private String returnOrderNo;

    @ExcelProperty("领奖金额")
    private String claimAmount;

    @ExcelProperty("领奖时间")
    private String claimTime;

    @ExcelProperty("发放单号")
    private String channelOrderNo;

    @ExcelProperty("生成时间")
    private String createTime;
}
