package org.dromara.fawrs.qrcode.service;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.masterdata.domain.Product;
import org.dromara.fawrs.masterdata.domain.ProductSku;
import org.dromara.fawrs.masterdata.domain.SkuBarcode;
import org.dromara.fawrs.masterdata.mapper.ProductMapper;
import org.dromara.fawrs.masterdata.mapper.ProductSkuMapper;
import org.dromara.fawrs.masterdata.mapper.SkuBarcodeMapper;
import org.dromara.fawrs.qrcode.domain.QrcodeBatchItem;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeBatchItemMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class QrcodeSkuService {

    private final ProductSkuMapper productSkuMapper;
    private final ProductMapper productMapper;
    private final SkuBarcodeMapper skuBarcodeMapper;
    private final QrcodeBatchItemMapper batchItemMapper;

    public SkuSnapshot requireSku(Long skuId) {
        return requireSku(skuId, null);
    }

    public SkuSnapshot requireBarcode(Long barcodeId, Long skuId) {
        if (barcodeId == null) {
            throw new ServiceException("请选择商品条码");
        }
        SkuBarcode barcode = skuBarcodeMapper.selectById(barcodeId);
        if (barcode == null || StringUtils.isBlank(barcode.getBarcode())) {
            throw new ServiceException("商品条码不存在");
        }
        checkCurrentTenant(barcode.getTenantId());
        if (skuId == null || !skuId.equals(barcode.getSkuId())) {
            throw new ServiceException("商品条码与 SKU 不匹配");
        }
        return requireSku(skuId, barcode.getBarcode().trim());
    }

    private SkuSnapshot requireSku(Long skuId, String selectedBarcode) {
        if (skuId == null) {
            throw new ServiceException("请选择商品 SKU");
        }
        ProductSku sku = productSkuMapper.selectById(skuId);
        if (sku == null || !"0".equals(sku.getStatus())) {
            throw new ServiceException("商品 SKU 不存在或已停用");
        }
        checkCurrentTenant(sku.getTenantId());
        Product product = productMapper.selectById(sku.getProductId());
        if (product == null || !"0".equals(product.getStatus())) {
            throw new ServiceException("商品不存在或已停用");
        }
        checkCurrentTenant(product.getTenantId());

        String barcode = selectedBarcode;
        if (StringUtils.isBlank(barcode)) {
            List<SkuBarcode> barcodes = skuBarcodeMapper.selectList(new LambdaQueryWrapper<SkuBarcode>()
                .eq(SkuBarcode::getSkuId, skuId)
                .orderByDesc(SkuBarcode::getIsPrimary)
                .orderByAsc(SkuBarcode::getId));
            barcode = barcodes.stream()
                .filter(item -> StringUtils.isNotBlank(item.getBarcode()))
                .map(SkuBarcode::getBarcode)
                .findFirst()
                .map(String::trim)
                .orElseThrow(() -> new ServiceException("商品 SKU 未维护厂家条码"));
        }
        return new SkuSnapshot(product.getId(), sku.getId(), barcode, product.getBrand(),
            product.getCode(), product.getName(), sku.getColorName(), sku.getSizeName(), product.getRetailPrice());
    }

    public SkuSnapshot requireByBarcode(String barcode) {
        if (StringUtils.isBlank(barcode)) {
            throw new ServiceException("条码不能为空");
        }
        SkuBarcode skuBarcode = skuBarcodeMapper.selectOne(new LambdaQueryWrapper<SkuBarcode>()
            .eq(SkuBarcode::getBarcode, barcode.trim())
            .last("limit 1"));
        if (skuBarcode == null) {
            throw new ServiceException("条码未匹配到已导入商品 SKU");
        }
        return requireSku(skuBarcode.getSkuId(), skuBarcode.getBarcode().trim());
    }

    public SkuSnapshot displayOf(QrcodeUniqueCode code) {
        if (code == null) {
            return null;
        }
        SkuSnapshot snapshot = batchSnapshot(code);
        if (snapshot == null) {
            snapshot = skuSnapshot(code.getTenantId(), code.getSkuId(), code.getBarcode());
        }
        if (snapshot == null && StringUtils.isNotBlank(code.getBarcode())) {
            SkuBarcode barcode = skuBarcodeMapper.selectOne(new LambdaQueryWrapper<SkuBarcode>()
                .eq(SkuBarcode::getBarcode, code.getBarcode().trim())
                .last("limit 1"));
            if (barcode != null && sameTenant(code.getTenantId(), barcode.getTenantId())) {
                snapshot = skuSnapshot(code.getTenantId(), barcode.getSkuId(), barcode.getBarcode());
            }
        }
        if (snapshot != null) {
            return snapshot;
        }
        return new SkuSnapshot(code.getProductId(), code.getSkuId(), code.getBarcode(), null,
            null, null, null, null, null);
    }

    private SkuSnapshot batchSnapshot(QrcodeUniqueCode code) {
        if (code.getBatchItemId() == null) {
            return null;
        }
        QrcodeBatchItem item = batchItemMapper.selectById(code.getBatchItemId());
        if (item == null || !sameTenant(code.getTenantId(), item.getTenantId())
            || StringUtils.isBlank(item.getProductSnapshot())) {
            return null;
        }
        try {
            JSONObject values = JSONUtil.parseObj(item.getProductSnapshot());
            return new SkuSnapshot(item.getProductId(), item.getSkuId(),
                StringUtils.blankToDefault(values.getStr("barcode"), item.getBarcodeSnapshot()),
                values.getStr("brand"), values.getStr("productCode"), values.getStr("productName"),
                values.getStr("colorName"), values.getStr("sizeName"), values.getBigDecimal("retailPrice"));
        } catch (Exception ignored) {
            return null;
        }
    }

    private SkuSnapshot skuSnapshot(String tenantId, Long skuId, String fallbackBarcode) {
        if (skuId == null) {
            return null;
        }
        ProductSku sku = productSkuMapper.selectById(skuId);
        if (sku == null || !sameTenant(tenantId, sku.getTenantId())) {
            return null;
        }
        Product product = productMapper.selectById(sku.getProductId());
        if (product == null || !sameTenant(tenantId, product.getTenantId())) {
            return null;
        }
        String barcode = fallbackBarcode;
        List<SkuBarcode> barcodes = skuBarcodeMapper.selectList(new LambdaQueryWrapper<SkuBarcode>()
            .eq(SkuBarcode::getSkuId, skuId)
            .orderByDesc(SkuBarcode::getIsPrimary)
            .orderByAsc(SkuBarcode::getId));
        if (StringUtils.isBlank(barcode)) {
            barcode = barcodes.stream()
                .filter(item -> StringUtils.isNotBlank(item.getBarcode()))
                .map(SkuBarcode::getBarcode)
                .findFirst()
                .orElse(null);
        }
        return new SkuSnapshot(product.getId(), sku.getId(), barcode, product.getBrand(), product.getCode(),
            product.getName(), sku.getColorName(), sku.getSizeName(), product.getRetailPrice());
    }

    private boolean sameTenant(String expected, String actual) {
        return StringUtils.isBlank(expected) || expected.equals(actual);
    }

    public TableDataInfo<Map<String, Object>> pageOptions(String keyword, PageQuery pageQuery) {
        String tenantId = TenantHelper.getTenantId();
        String normalizedKeyword = StringUtils.isBlank(keyword) ? null : keyword.trim();
        Page<Map<String, Object>> page = pageQuery.build();
        IPage<Map<String, Object>> result = productSkuMapper.selectQrcodeOptions(page, tenantId, normalizedKeyword);
        return TableDataInfo.build(result);
    }

    private void checkCurrentTenant(String rowTenantId) {
        String currentTenantId = TenantHelper.getTenantId();
        if (StringUtils.isNotBlank(currentTenantId) && !currentTenantId.equals(rowTenantId)) {
            throw new ServiceException("商品不属于当前企业");
        }
    }

    public record SkuSnapshot(Long productId, Long skuId, String barcode, String brand, String productCode,
                              String productName, String colorName, String sizeName, BigDecimal retailPrice) {
    }
}
