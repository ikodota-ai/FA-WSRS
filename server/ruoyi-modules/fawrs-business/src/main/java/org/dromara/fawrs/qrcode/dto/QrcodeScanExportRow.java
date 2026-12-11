package org.dromara.fawrs.qrcode.dto;

import cn.idev.excel.annotation.ExcelIgnoreUnannotated;
import cn.idev.excel.annotation.ExcelProperty;
import lombok.Data;

@Data
@ExcelIgnoreUnannotated
public class QrcodeScanExportRow {

    @ExcelProperty("扫码时间")
    private String time;

    @ExcelProperty("溯源码")
    private String traceCode;

    @ExcelProperty("场景")
    private String scene;

    @ExcelProperty("结果")
    private String result;

    @ExcelProperty("异常原因")
    private String reason;

    @ExcelProperty("扫码人类型")
    private String scannerType;

    @ExcelProperty("扫码人")
    private String scannerId;

    @ExcelProperty("IP")
    private String ip;

    @ExcelProperty("User-Agent")
    private String userAgent;

    @ExcelProperty("商家")
    private String merchantName;

    @ExcelProperty("门店")
    private String storeName;
}
