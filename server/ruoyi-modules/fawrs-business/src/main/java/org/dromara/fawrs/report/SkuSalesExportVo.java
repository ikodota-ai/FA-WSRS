package org.dromara.fawrs.report;

import cn.idev.excel.annotation.ExcelProperty;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

@Data
public class SkuSalesExportVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @ExcelProperty("货号")
    private String productCode;
    @ExcelProperty("品名")
    private String productName;
    @ExcelProperty("品牌")
    private String brand;
    @ExcelProperty("颜色")
    private String colorName;
    @ExcelProperty("尺码")
    private String sizeName;
    @ExcelProperty("条码")
    private String barcode;
    @ExcelProperty("销售件数")
    private Integer saleQty;
    @ExcelProperty("退货件数")
    private Integer returnedQty;
    @ExcelProperty("净销售件数")
    private Integer netQty;
}
