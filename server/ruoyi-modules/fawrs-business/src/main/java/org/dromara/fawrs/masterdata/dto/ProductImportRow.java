package org.dromara.fawrs.masterdata.dto;

import cn.idev.excel.annotation.ExcelIgnore;
import cn.idev.excel.annotation.ExcelProperty;
import lombok.Data;

@Data
public class ProductImportRow {
    @ExcelProperty("品牌")
    private String brand;
    @ExcelProperty("货号")
    private String code;
    @ExcelProperty("品名")
    private String name;
    @ExcelProperty("颜色")
    private String colorName;
    @ExcelProperty("尺码")
    private String sizeName;
    @ExcelProperty("条码")
    private String barcode;
    @ExcelProperty("吊牌价")
    private String retailPrice;
    @ExcelProperty("大类")
    private String category;
    @ExcelProperty("小类")
    private String subcategory;
    @ExcelProperty("年份")
    private String year;
    @ExcelProperty("季节")
    private String season;
    @ExcelProperty("系列")
    private String series;
    @ExcelProperty("波段")
    private String wave;
    @ExcelProperty("面料")
    private String fabric;
    @ExcelIgnore
    private int rowNumber;
}
