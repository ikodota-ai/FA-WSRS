package org.dromara.fawrs.qrcode.dto;

import cn.idev.excel.annotation.ExcelIgnoreUnannotated;
import cn.idev.excel.annotation.ExcelProperty;
import lombok.Data;

@Data
@ExcelIgnoreUnannotated
public class QrcodePaymentExportRow {

    @ExcelProperty("溯源码")
    private String traceCode;

    @ExcelProperty("活动")
    private String activityName;

    @ExcelProperty("商家")
    private String merchantName;

    @ExcelProperty("门店")
    private String storeName;

    @ExcelProperty("脱敏领奖人")
    private String externalUserid;

    @ExcelProperty("金额（元）")
    private String amount;

    @ExcelProperty("奖项")
    private String prizeName;

    @ExcelProperty("通道")
    private String channel;

    @ExcelProperty("发放状态")
    private String status;

    @ExcelProperty("商户单号")
    private String mchBillNo;

    @ExcelProperty("通道单号")
    private String channelOrderNo;

    @ExcelProperty("失败码")
    private String failCode;

    @ExcelProperty("失败原因")
    private String failReason;

    @ExcelProperty("查询次数")
    private Integer queryCount;

    @ExcelProperty("最后查询时间")
    private String lastQueryTime;

    @ExcelProperty("创建时间")
    private String createTime;

    @ExcelProperty("成功时间")
    private String successTime;
}
