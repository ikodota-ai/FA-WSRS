package org.dromara.fawrs.mall.dto;

import cn.idev.excel.annotation.ExcelIgnore;
import cn.idev.excel.annotation.ExcelProperty;
import lombok.Data;

@Data
public class MallOrderExcelRow {

    @ExcelProperty("外部订单号")
    private String externalOrderNo;

    @ExcelProperty("商品条码")
    private String barcode;

    @ExcelProperty("货号")
    private String productCode;

    @ExcelProperty("颜色")
    private String colorName;

    @ExcelProperty("尺码")
    private String sizeName;

    @ExcelProperty("数量")
    private Integer qty;

    @ExcelProperty("下单时间")
    private String orderTime;

    @ExcelProperty("门店编码")
    private String storeCode;

    @ExcelProperty("店员账号或分销员ID")
    private String salespersonKey;

    @ExcelProperty("备注")
    private String remark;

    @ExcelIgnore
    private Integer rowNo;
}
