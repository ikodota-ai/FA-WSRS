package org.dromara.fawrs.qrcode.service;

import cn.idev.excel.annotation.ExcelProperty;
import lombok.Data;

/**
 * 活码导入 Excel 行（列：条码/数量/序号长度/批次号名称）
 */
@Data
public class QrcodeImportRow {

    @ExcelProperty("条码")
    private String barcode;

    @ExcelProperty("数量")
    private Integer quantity;

    @ExcelProperty("序号长度")
    private Integer seqLen;

    @ExcelProperty("批次号名称")
    private String batchName;
}
