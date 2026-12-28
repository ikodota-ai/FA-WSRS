package org.dromara.fawrs.sales.dto;

import cn.idev.excel.annotation.ExcelIgnore;
import cn.idev.excel.annotation.ExcelProperty;
import lombok.Data;

/**
 * 商城销售补报 Excel 行；一行对应一枚溯源码。
 */
@Data
public class MallSaleImportRow {

    @ExcelProperty("外部订单号")
    private String externalOrderNo;

    @ExcelProperty("店员账号或分销员ID")
    private String salespersonKey;

    @ExcelProperty("门店编码")
    private String storeCode;

    @ExcelProperty("销售时间")
    private String saleTime;

    @ExcelProperty("溯源码URL或码值")
    private String traceCode;

    @ExcelProperty("备注")
    private String remark;

    @ExcelIgnore
    private Integer rowNumber;

    @ExcelIgnore
    private Long skuId;

    @ExcelIgnore
    private String barcode;
}
