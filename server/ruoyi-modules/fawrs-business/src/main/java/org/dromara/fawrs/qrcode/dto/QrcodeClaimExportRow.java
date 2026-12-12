package org.dromara.fawrs.qrcode.dto;

import cn.idev.excel.annotation.ExcelIgnoreUnannotated;
import cn.idev.excel.annotation.ExcelProperty;
import lombok.Data;

@Data
@ExcelIgnoreUnannotated
public class QrcodeClaimExportRow {

    @ExcelProperty("领取时间")
    private String time;

    @ExcelProperty("溯源码")
    private String traceCode;

    @ExcelProperty("活动")
    private String activityName;

    @ExcelProperty("外部联系人")
    private String externalUserid;

    @ExcelProperty("金额（元）")
    private String amount;

    @ExcelProperty("奖项")
    private String prizeName;

    @ExcelProperty("通道")
    private String channel;

    @ExcelProperty("状态")
    private String status;

    @ExcelProperty("商户单号")
    private String channelOrderNo;

    @ExcelProperty("失败原因")
    private String failReason;

    @ExcelProperty("商家")
    private String merchantName;

    @ExcelProperty("门店")
    private String storeName;
}
