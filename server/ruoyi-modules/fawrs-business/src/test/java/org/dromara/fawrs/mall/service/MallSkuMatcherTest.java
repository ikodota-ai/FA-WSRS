package org.dromara.fawrs.mall.service;

import org.dromara.fawrs.masterdata.domain.Product;
import org.dromara.fawrs.masterdata.domain.ProductSku;
import org.dromara.fawrs.masterdata.domain.SkuBarcode;
import org.dromara.fawrs.masterdata.mapper.ProductMapper;
import org.dromara.fawrs.masterdata.mapper.ProductSkuMapper;
import org.dromara.fawrs.masterdata.mapper.SkuBarcodeMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class MallSkuMatcherTest {

    @Mock
    private SkuBarcodeMapper barcodeMapper;
    @Mock
    private ProductSkuMapper skuMapper;
    @Mock
    private ProductMapper productMapper;
    @InjectMocks
    private MallSkuMatcher matcher;

    @Test
    void returnsEmptyWhenNeitherBarcodeNorStyleMatches() {
        when(barcodeMapper.selectOne(any())).thenReturn(null);
        when(productMapper.selectOne(any())).thenReturn(null);

        MallSkuMatcher.Match result = matcher.match(
            "952446", "UNKNOWN", "NO-SUCH", "均色", "26");

        assertThat(result.found()).isFalse();
        assertThat(result.reason()).contains("FA 无此商品/SKU");
    }

    @Test
    void barcodeTakesPriorityAndReturnsProductSnapshot() {
        when(barcodeMapper.selectOne(any())).thenReturn(barcode());
        when(skuMapper.selectById(10L)).thenReturn(sku());
        when(productMapper.selectById(1L)).thenReturn(product());

        MallSkuMatcher.Match result = matcher.match(
            "952446", "BT001", "IGNORED-STYLE", "其他颜色", "99");

        assertThat(result.found()).isTrue();
        assertThat(result.skuId()).isEqualTo(10L);
        assertThat(result.productCode()).isEqualTo("271012000001");
        assertThat(result.barcode()).isEqualTo("BT001");
        assertThat(result.retailPrice()).isEqualByComparingTo(new BigDecimal("199.00"));
    }

    @Test
    void fallsBackToProductCodeColorAndSize() {
        when(barcodeMapper.selectOne(any())).thenReturn(null);
        when(productMapper.selectOne(any())).thenReturn(product());
        when(skuMapper.selectOne(any())).thenReturn(sku());

        MallSkuMatcher.Match result = matcher.match(
            "952446", "UNKNOWN", "271012000001", "均色", "26");

        assertThat(result.found()).isTrue();
        assertThat(result.skuId()).isEqualTo(10L);
        assertThat(result.colorName()).isEqualTo("均色");
        assertThat(result.sizeName()).isEqualTo("26");
    }

    private SkuBarcode barcode() {
        SkuBarcode barcode = new SkuBarcode();
        barcode.setTenantId("952446");
        barcode.setSkuId(10L);
        barcode.setBarcode("BT001");
        return barcode;
    }

    private ProductSku sku() {
        ProductSku sku = new ProductSku();
        sku.setId(10L);
        sku.setTenantId("952446");
        sku.setProductId(1L);
        sku.setColorName("均色");
        sku.setSizeName("26");
        sku.setStatus("0");
        return sku;
    }

    private Product product() {
        Product product = new Product();
        product.setId(1L);
        product.setTenantId("952446");
        product.setCode("271012000001");
        product.setName("鞋垫");
        product.setRetailPrice(new BigDecimal("199.00"));
        product.setStatus("0");
        return product;
    }
}
