package org.dromara.fawrs.masterdata.dto;

import lombok.Data;

import java.util.List;

/**
 * 商品保存入参（含 SKU 与条码）
 */
@Data
public class ProductSaveBody {
    private Long id;
    private String code;
    private String name;
    private String category;
    private String subcategory;
    private String brand;
    private String year;
    private String season;
    private String series;
    private String wave;
    private String gender;
    private String fabric;
    private String supplier;
    private String retailPrice;
    private String remark;
    private List<SkuInput> skus;

    @Data
    public static class SkuInput {
        private Long id;
        private String colorCode;
        private String colorName;
        private String sizeCode;
        private String sizeName;
        private List<BarcodeInput> barcodes;
    }

    @Data
    public static class BarcodeInput {
        private String barcode;
        private String barcodeType;
        private String isPrimary;
    }
}
