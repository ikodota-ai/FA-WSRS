package org.dromara.fawrs.masterdata.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.masterdata.domain.Product;
import org.dromara.fawrs.masterdata.domain.ProductSku;
import org.dromara.fawrs.masterdata.domain.SkuBarcode;
import org.dromara.fawrs.masterdata.dto.ProductSaveBody;
import org.dromara.fawrs.masterdata.mapper.ProductMapper;
import org.dromara.fawrs.masterdata.mapper.ProductSkuMapper;
import org.dromara.fawrs.masterdata.mapper.SkuBarcodeMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 商品主数据（批发商后台 + OCR/ERP 建档共用）
 */
@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductMapper productMapper;
    private final ProductSkuMapper productSkuMapper;
    private final SkuBarcodeMapper skuBarcodeMapper;

    public TableDataInfo<Product> pageList(String keyword, PageQuery pageQuery) {
        LambdaQueryWrapper<Product> wrapper = new LambdaQueryWrapper<Product>()
            .and(StringUtils.isNotBlank(keyword), w -> w.like(Product::getName, keyword).or().like(Product::getCode, keyword))
            .orderByDesc(Product::getId);
        Page<Product> page = productMapper.selectPage(pageQuery.build(), wrapper);
        return TableDataInfo.build(page);
    }

    public Map<String, Object> detail(Long id) {
        Product product = checkExists(id);
        List<ProductSku> skus = productSkuMapper.selectList(new LambdaQueryWrapper<ProductSku>()
            .eq(ProductSku::getProductId, id).orderByAsc(ProductSku::getId));
        List<Long> skuIds = skus.stream().map(ProductSku::getId).toList();
        List<SkuBarcode> barcodes = skuIds.isEmpty() ? List.of() : skuBarcodeMapper.selectList(
            new LambdaQueryWrapper<SkuBarcode>().in(SkuBarcode::getSkuId, skuIds));
        Map<String, Object> result = new HashMap<>();
        result.put("product", product);
        result.put("skus", skus);
        result.put("barcodes", barcodes);
        return result;
    }

    /**
     * 保存（新建/更新）商品 + 全量替换 SKU 与条码
     */
    @Transactional(rollbackFor = Exception.class)
    public Long save(ProductSaveBody body, String source) {
        if (StringUtils.isBlank(body.getCode()) || StringUtils.isBlank(body.getName())) {
            throw new ServiceException("货号与款名不能为空");
        }
        if (body.getSkus() == null || body.getSkus().isEmpty()) {
            throw new ServiceException("至少需要一个 SKU（颜色+尺码）");
        }
        String tenantId = LoginHelper.getTenantId();
        BigDecimal retailPrice = parsePrice(body.getRetailPrice());

        Product product = body.getId() != null ? checkExists(body.getId()) : new Product();
        product.setCode(body.getCode());
        product.setName(body.getName());
        product.setCategory(body.getCategory());
        product.setSubcategory(body.getSubcategory());
        product.setBrand(StringUtils.trimToEmpty(body.getBrand()));
        product.setYear(body.getYear());
        product.setSeason(body.getSeason());
        product.setSeries(body.getSeries());
        product.setWave(body.getWave());
        product.setGender(body.getGender());
        product.setFabric(body.getFabric());
        product.setSupplier(body.getSupplier());
        product.setRetailPrice(retailPrice);
        product.setRemark(body.getRemark());
        if (product.getId() == null) {
            checkCodeUnique(product.getCode(), product.getBrand(), null);
            product.setTenantId(tenantId);
            product.setSource(source);
            product.setStatus("0");
            product.setCreateTime(LocalDateTime.now());
            productMapper.insert(product);
        } else {
            checkCodeUnique(product.getCode(), product.getBrand(), product.getId());
            product.setUpdateTime(LocalDateTime.now());
            productMapper.updateById(product);
            // 全量删除旧 SKU 与条码（单据明细存快照，不受影响）
            List<Long> oldSkuIds = productSkuMapper.selectList(new LambdaQueryWrapper<ProductSku>()
                .eq(ProductSku::getProductId, product.getId())).stream().map(ProductSku::getId).toList();
            if (!oldSkuIds.isEmpty()) {
                skuBarcodeMapper.delete(new LambdaQueryWrapper<SkuBarcode>().in(SkuBarcode::getSkuId, oldSkuIds));
                productSkuMapper.deleteBatchIds(oldSkuIds);
            }
        }

        // 校验条码在请求内不重复、且租户内不冲突
        Set<String> seen = new HashSet<>();
        for (ProductSaveBody.SkuInput sku : body.getSkus()) {
            validateSku(sku);
            if (sku.getBarcodes() == null || sku.getBarcodes().isEmpty()) {
                throw new ServiceException("SKU[" + sku.getColorName() + "/" + sku.getSizeName() + "]至少需要一个条码");
            }
            for (ProductSaveBody.BarcodeInput barcode : sku.getBarcodes()) {
                String code = StringUtils.trim(barcode.getBarcode());
                if (StringUtils.isBlank(code)) {
                    throw new ServiceException("条码不能为空");
                }
                if (!seen.add(code)) {
                    throw new ServiceException("条码重复：" + code);
                }
                checkBarcodeUnique(code);
            }
        }

        // 重建 SKU 与条码
        List<Long> skuIds = new ArrayList<>();
        for (ProductSaveBody.SkuInput sku : body.getSkus()) {
            ProductSku entity = new ProductSku();
            entity.setTenantId(tenantId);
            entity.setProductId(product.getId());
            entity.setColorCode(StringUtils.trim(sku.getColorCode()));
            entity.setColorName(StringUtils.trim(sku.getColorName()));
            entity.setSizeCode(StringUtils.trim(sku.getSizeCode()));
            entity.setSizeName(StringUtils.trim(sku.getSizeName()));
            entity.setSkuCode(product.getCode() + entity.getColorCode() + entity.getSizeCode());
            entity.setStatus("0");
            entity.setCreateTime(LocalDateTime.now());
            productSkuMapper.insert(entity);
            skuIds.add(entity.getId());
            for (ProductSaveBody.BarcodeInput barcode : sku.getBarcodes()) {
                SkuBarcode bc = new SkuBarcode();
                bc.setTenantId(tenantId);
                bc.setSkuId(entity.getId());
                bc.setBarcode(StringUtils.trim(barcode.getBarcode()));
                bc.setBarcodeType(StringUtils.isBlank(barcode.getBarcodeType()) ? "code128" : barcode.getBarcodeType());
                bc.setIsPrimary("1".equals(barcode.getIsPrimary()) ? "1" : "0");
                bc.setCreateTime(LocalDateTime.now());
                skuBarcodeMapper.insert(bc);
            }
        }
        return product.getId();
    }

    public void changeStatus(Long id, String status) {
        checkExists(id);
        Product product = new Product();
        product.setId(id);
        product.setStatus(status);
        product.setUpdateTime(LocalDateTime.now());
        productMapper.updateById(product);
    }

    /** 条码 → SKU + 商品（报销售命中） */
    public Map<String, Object> findByBarcode(String barcode) {
        if (StringUtils.isBlank(barcode)) {
            return null;
        }
        SkuBarcode bc = skuBarcodeMapper.selectOne(new LambdaQueryWrapper<SkuBarcode>()
            .eq(SkuBarcode::getBarcode, StringUtils.trim(barcode)));
        if (bc == null) {
            return null;
        }
        return findBySkuId(bc.getSkuId(), bc.getBarcode());
    }

    /** SKU → SKU + 商品 + 主识别码（溯源码上报的权威商品依据） */
    public Map<String, Object> findBySkuId(Long skuId) {
        if (skuId == null) {
            return null;
        }
        SkuBarcode primary = skuBarcodeMapper.selectOne(new LambdaQueryWrapper<SkuBarcode>()
            .eq(SkuBarcode::getSkuId, skuId)
            .orderByDesc(SkuBarcode::getIsPrimary)
            .orderByAsc(SkuBarcode::getId)
            .last("limit 1"));
        return findBySkuId(skuId, primary == null ? null : primary.getBarcode());
    }

    private Map<String, Object> findBySkuId(Long skuId, String barcode) {
        ProductSku sku = productSkuMapper.selectById(skuId);
        if (sku == null || !"0".equals(sku.getStatus())) {
            return null;
        }
        Product product = productMapper.selectById(sku.getProductId());
        if (product == null || !"0".equals(product.getStatus())) {
            return null;
        }
        Map<String, Object> result = new HashMap<>();
        result.put("sku", sku);
        result.put("product", product);
        result.put("barcode", barcode);
        return result;
    }

    private void checkBarcodeUnique(String barcode) {
        Long count = skuBarcodeMapper.selectCount(new LambdaQueryWrapper<SkuBarcode>()
            .eq(SkuBarcode::getBarcode, barcode));
        if (count > 0) {
            throw new ServiceException("条码已存在：" + barcode);
        }
    }

    /**
     * 极简建档（OCR/ERP 未知条码兜底）：创建 商品+SKU+条码 三件套，返回与 findByBarcode 相同结构
     * productCode 为空时以条码为货号；货号冲突时追加条码后 4 位
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createMinimal(String tenantId, String barcode, String productCode,
                                             String productName, String colorName, String sizeName,
                                             BigDecimal retailPrice, String source) {
        if (StringUtils.isAnyBlank(barcode, productName, colorName, sizeName)) {
            throw new ServiceException("建档字段不完整（条码/款名/颜色/尺码必填）");
        }
        String code = StringUtils.isBlank(productCode) ? barcode : productCode.trim();
        Long codeConflict = productMapper.selectCount(new LambdaQueryWrapper<Product>()
            .eq(Product::getCode, code).eq(Product::getTenantId, tenantId));
        if (codeConflict > 0) {
            code = code + "-" + barcode.substring(Math.max(0, barcode.length() - 4));
        }
        Product product = new Product();
        product.setTenantId(tenantId);
        product.setCode(code);
        product.setName(productName.trim());
        product.setRetailPrice(retailPrice == null ? BigDecimal.ZERO.setScale(2, java.math.RoundingMode.HALF_UP)
            : retailPrice.setScale(2, java.math.RoundingMode.HALF_UP));
        product.setSource(source);
        product.setStatus("0");
        product.setRemark("OCR".equalsIgnoreCase(source) ? "OCR 自动建档" : "ERP 同步建档");
        product.setCreateTime(LocalDateTime.now());
        productMapper.insert(product);

        ProductSku sku = new ProductSku();
        sku.setTenantId(tenantId);
        sku.setProductId(product.getId());
        sku.setColorCode(colorName.trim());
        sku.setColorName(colorName.trim());
        sku.setSizeCode(sizeName.trim());
        sku.setSizeName(sizeName.trim());
        sku.setStatus("0");
        sku.setCreateTime(LocalDateTime.now());
        productSkuMapper.insert(sku);

        SkuBarcode skuBarcode = new SkuBarcode();
        skuBarcode.setTenantId(tenantId);
        skuBarcode.setSkuId(sku.getId());
        skuBarcode.setBarcode(barcode.trim());
        skuBarcode.setBarcodeType("CODE128");
        skuBarcode.setIsPrimary("1");
        skuBarcode.setCreateTime(LocalDateTime.now());
        skuBarcodeMapper.insert(skuBarcode);

        Map<String, Object> result = new HashMap<>();
        result.put("sku", sku);
        result.put("product", product);
        result.put("barcode", skuBarcode.getBarcode());
        return result;
    }

    private void validateSku(ProductSaveBody.SkuInput sku) {
        if (StringUtils.isBlank(sku.getColorCode()) || StringUtils.isBlank(sku.getColorName())
            || StringUtils.isBlank(sku.getSizeCode()) || StringUtils.isBlank(sku.getSizeName())) {
            throw new ServiceException("SKU 的颜色编码/名称与尺码编码/名称不能为空");
        }
    }

    private BigDecimal parsePrice(String retailPrice) {
        if (StringUtils.isBlank(retailPrice)) {
            return BigDecimal.ZERO.setScale(2, java.math.RoundingMode.HALF_UP);
        }
        try {
            return new BigDecimal(retailPrice).setScale(2, java.math.RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            throw new ServiceException("吊牌价格式不正确");
        }
    }

    private Product checkExists(Long id) {
        Product product = productMapper.selectById(id);
        if (product == null) {
            throw new ServiceException("商品不存在");
        }
        return product;
    }

    private void checkCodeUnique(String code, String brand, Long excludeId) {
        Long count = productMapper.selectCount(new LambdaQueryWrapper<Product>()
            .eq(Product::getCode, code)
            .eq(Product::getBrand, StringUtils.trimToEmpty(brand))
            .ne(excludeId != null, Product::getId, excludeId));
        if (count > 0) {
            throw new ServiceException("该品牌下货号已存在：" + code);
        }
    }
}
