package org.dromara.fawrs.report;

public record SkuSalesRow(String productCode, String productName, String brand,
                          String colorName, String sizeName, String barcode,
                          int saleQty, int returnedQty, int netQty) {
}
