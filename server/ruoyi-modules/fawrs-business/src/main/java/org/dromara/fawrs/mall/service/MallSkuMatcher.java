package org.dromara.fawrs.mall.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.dromara.fawrs.masterdata.domain.Product;
import org.dromara.fawrs.masterdata.domain.ProductSku;
import org.dromara.fawrs.masterdata.domain.SkuBarcode;
import org.dromara.fawrs.masterdata.mapper.ProductMapper;
import org.dromara.fawrs.masterdata.mapper.ProductSkuMapper;
import org.dromara.fawrs.masterdata.mapper.SkuBarcodeMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
public class MallSkuMatcher {

    private final SkuBarcodeMapper barcodeMapper;
    private final ProductSkuMapper skuMapper;
    private final ProductMapper productMapper;

    public Match match(String tenantId, String barcode, String productCode,
                        String colorName, String sizeName) {
        String normalizedBarcode = trim(barcode);
        if (normalizedBarcode != null) {
            SkuBarcode barcodeRow = barcodeMapper.selectOne(Wrappers.<SkuBarcode>lambdaQuery()
                .eq(SkuBarcode::getTenantId, tenantId)
                .eq(SkuBarcode::getBarcode, normalizedBarcode)
                .last("limit 1"));
            if (barcodeRow != null) {
                return snapshot(tenantId, barcodeRow.getSkuId(), normalizedBarcode);
            }
        }

        String normalizedCode = trim(productCode);
        String normalizedColor = trim(colorName);
        String normalizedSize = trim(sizeName);
        if (normalizedCode == null || normalizedColor == null || normalizedSize == null) {
            return missed(normalizedBarcode, normalizedCode);
        }

        Product product = productMapper.selectOne(Wrappers.<Product>lambdaQuery()
            .eq(Product::getTenantId, tenantId)
            .eq(Product::getCode, normalizedCode)
            .eq(Product::getStatus, "0")
            .last("limit 1"));
        if (product == null) {
            return missed(normalizedBarcode, normalizedCode);
        }

        ProductSku sku = skuMapper.selectOne(Wrappers.<ProductSku>lambdaQuery()
            .eq(ProductSku::getTenantId, tenantId)
            .eq(ProductSku::getProductId, product.getId())
            .eq(ProductSku::getColorName, normalizedColor)
            .eq(ProductSku::getSizeName, normalizedSize)
            .eq(ProductSku::getStatus, "0")
            .last("limit 1"));
        if (sku == null) {
            return missed(normalizedBarcode, normalizedCode);
        }
        return snapshot(product, sku, normalizedBarcode);
    }

    private Match snapshot(String tenantId, Long skuId, String barcode) {
        if (skuId == null) {
            return missed(barcode, null);
        }
        ProductSku sku = skuMapper.selectById(skuId);
        if (sku == null || !tenantId.equals(sku.getTenantId()) || !"0".equals(sku.getStatus())) {
            return missed(barcode, null);
        }
        Product product = productMapper.selectById(sku.getProductId());
        if (product == null || !tenantId.equals(product.getTenantId()) || !"0".equals(product.getStatus())) {
            return missed(barcode, null);
        }
        return snapshot(product, sku, barcode);
    }

    private Match snapshot(Product product, ProductSku sku, String barcode) {
        return new Match(true, sku.getId(), product.getId(), barcode,
            product.getCode(), product.getName(), sku.getColorName(), sku.getSizeName(),
            product.getRetailPrice(), null);
    }

    private Match missed(String barcode, String productCode) {
        String target = barcode != null ? "条码 " + barcode : "货号 " + productCode;
        return Match.missed("FA 无此商品/SKU：" + target);
    }

    private String trim(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public record Match(boolean found, Long skuId, Long productId, String barcode,
                        String productCode, String productName, String colorName,
                        String sizeName, BigDecimal retailPrice, String reason) {

        public static Match missed(String reason) {
            return new Match(false, null, null, null, null, null, null, null, null, reason);
        }
    }
}
