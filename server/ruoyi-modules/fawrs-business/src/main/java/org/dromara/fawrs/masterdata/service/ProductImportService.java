package org.dromara.fawrs.masterdata.service;

import cn.idev.excel.FastExcel;
import cn.idev.excel.context.AnalysisContext;
import cn.idev.excel.event.AnalysisEventListener;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.masterdata.domain.Product;
import org.dromara.fawrs.masterdata.domain.ProductSku;
import org.dromara.fawrs.masterdata.domain.SkuBarcode;
import org.dromara.fawrs.masterdata.dto.ProductImportResult;
import org.dromara.fawrs.masterdata.dto.ProductImportRow;
import org.dromara.fawrs.masterdata.mapper.ProductMapper;
import org.dromara.fawrs.masterdata.mapper.ProductSkuMapper;
import org.dromara.fawrs.masterdata.mapper.SkuBarcodeMapper;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@Slf4j
public class ProductImportService {

    private static final String[] HEADERS = {
        "品牌", "货号", "品名", "颜色", "尺码", "条码", "吊牌价",
        "大类", "小类", "年份", "季节", "系列", "波段", "面料"
    };

    private final ProductMapper productMapper;
    private final ProductSkuMapper productSkuMapper;
    private final SkuBarcodeMapper skuBarcodeMapper;
    private final TransactionTemplate transactionTemplate;

    public ProductImportService(ProductMapper productMapper, ProductSkuMapper productSkuMapper,
                                SkuBarcodeMapper skuBarcodeMapper, PlatformTransactionManager transactionManager) {
        this.productMapper = productMapper;
        this.productSkuMapper = productSkuMapper;
        this.skuBarcodeMapper = skuBarcodeMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public void downloadTemplate(OutputStream outputStream) throws IOException {
        try (Workbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("商品导入");
            Row header = sheet.createRow(0);
            for (int index = 0; index < HEADERS.length; index++) {
                header.createCell(index).setCellValue(HEADERS[index]);
                sheet.setColumnWidth(index, 18 * 256);
            }
            CellStyle textStyle = workbook.createCellStyle();
            textStyle.setDataFormat(workbook.createDataFormat().getFormat("@"));
            sheet.setDefaultColumnStyle(5, textStyle);
            sheet.createFreezePane(0, 1);
            workbook.write(outputStream);
        }
    }

    public ProductImportResult importExcel(InputStream inputStream) {
        List<ProductImportRow> rows = new ArrayList<>();
        FastExcel.read(inputStream, ProductImportRow.class, new AnalysisEventListener<ProductImportRow>() {
            @Override
            public void invoke(ProductImportRow row, AnalysisContext context) {
                row.setRowNumber(context.readRowHolder().getRowIndex() + 1);
                rows.add(row);
            }

            @Override
            public void doAfterAllAnalysed(AnalysisContext context) {
            }
        }).sheet().doRead();
        return importRows(rows);
    }

    private ProductImportResult importRows(List<ProductImportRow> rows) {
        if (rows.isEmpty()) {
            throw new ServiceException("Excel 中没有商品数据");
        }
        ProductImportResult result = new ProductImportResult();
        result.setTotal(rows.size());
        String tenantId = LoginHelper.getTenantId();
        Map<SkuKey, List<ProductImportRow>> groupedRows = new LinkedHashMap<>();
        Map<ProductImportRow, String> rowErrors = new IdentityHashMap<>();
        Set<RowSignature> seenRows = new HashSet<>();
        List<ProductImportRow> activeRows = new ArrayList<>();
        for (ProductImportRow row : rows) {
            normalize(row);
            if (!seenRows.add(RowSignature.from(row))) {
                result.setSkipped(result.getSkipped() + 1);
                continue;
            }
            activeRows.add(row);
            String validationError = validateRow(row);
            if (validationError != null) {
                rowErrors.put(row, validationError);
            }
            ProductKey productKey = new ProductKey(tenantId, row.getBrand(), row.getCode());
            SkuKey skuKey = new SkuKey(productKey, row.getColorName(), row.getSizeName());
            groupedRows.computeIfAbsent(skuKey, key -> new ArrayList<>()).add(row);
        }

        validateProductConsistency(groupedRows, rowErrors);
        validateCrossSkuBarcodes(groupedRows, rowErrors);
        Set<ProductKey> existingProducts = findExistingProducts(tenantId, groupedRows.keySet());
        Set<String> existingBarcodes = findExistingBarcodes(tenantId, activeRows);
        for (Map.Entry<SkuKey, List<ProductImportRow>> entry : groupedRows.entrySet()) {
            for (ProductImportRow row : entry.getValue()) {
                if (existingProducts.contains(entry.getKey().product())) {
                    rowErrors.putIfAbsent(row, "商品已存在，请使用后台商品编辑维护");
                } else if (existingBarcodes.contains(row.getBarcode())) {
                    rowErrors.putIfAbsent(row, "条码已存在：" + row.getBarcode());
                }
            }
        }

        Map<ProductKey, Product> createdProducts = new HashMap<>();
        for (Map.Entry<SkuKey, List<ProductImportRow>> entry : groupedRows.entrySet()) {
            SkuGroup group = new SkuGroup(entry.getKey(), entry.getValue());
            ProductImportRow invalidRow = group.rows().stream().filter(rowErrors::containsKey).findFirst().orElse(null);
            if (invalidRow != null) {
                for (ProductImportRow row : group.rows()) {
                    String message = rowErrors.getOrDefault(row,
                        "同 SKU 第 " + invalidRow.getRowNumber() + " 行校验失败，本组未导入");
                    result.setFailure(result.getFailure() + 1);
                    result.addError(row.getRowNumber(), row.getBarcode(), message);
                }
                continue;
            }
            try {
                Product product = transactionTemplate.execute(status -> {
                    Product current = createdProducts.get(group.key().product());
                    if (current == null) {
                        current = insertProduct(group);
                    }
                    ProductSku sku = insertSku(current, group.key());
                    insertBarcodes(sku, group.rows());
                    return current;
                });
                createdProducts.putIfAbsent(group.key().product(), product);
                result.setSuccess(result.getSuccess() + group.rows().size());
            } catch (DataAccessException exception) {
                log.warn("商品 Excel 导入 SKU 分组写入失败", exception);
                String message = exception instanceof DuplicateKeyException
                    ? "商品或条码已存在，当前 SKU 组已回滚" : "数据库写入失败，当前 SKU 组已回滚";
                for (ProductImportRow row : group.rows()) {
                    result.setFailure(result.getFailure() + 1);
                    result.addError(row.getRowNumber(), row.getBarcode(), message);
                }
            }
        }
        return result;
    }

    private void validateProductConsistency(Map<SkuKey, List<ProductImportRow>> groupedRows,
                                            Map<ProductImportRow, String> rowErrors) {
        Map<ProductKey, ProductAttributes> attributesByProduct = new HashMap<>();
        Set<ProductKey> inconsistentProducts = new HashSet<>();
        for (List<ProductImportRow> productRows : groupedRows.values()) {
            for (ProductImportRow row : productRows) {
                ProductKey productKey = new ProductKey(LoginHelper.getTenantId(), row.getBrand(), row.getCode());
                ProductAttributes attributes = ProductAttributes.from(row);
                ProductAttributes previous = attributesByProduct.putIfAbsent(productKey, attributes);
                if (previous != null && !previous.equals(attributes)) {
                    inconsistentProducts.add(productKey);
                }
            }
        }
        for (Map.Entry<SkuKey, List<ProductImportRow>> entry : groupedRows.entrySet()) {
            if (inconsistentProducts.contains(entry.getKey().product())) {
                for (ProductImportRow row : entry.getValue()) {
                    rowErrors.putIfAbsent(row, "同一商品的品名、吊牌价及商品资料不一致");
                }
            }
        }
    }

    private void validateCrossSkuBarcodes(Map<SkuKey, List<ProductImportRow>> groupedRows,
                                          Map<ProductImportRow, String> rowErrors) {
        Map<String, Set<SkuKey>> skusByBarcode = new HashMap<>();
        for (Map.Entry<SkuKey, List<ProductImportRow>> entry : groupedRows.entrySet()) {
            for (ProductImportRow row : entry.getValue()) {
                if (StringUtils.isNotBlank(row.getBarcode())) {
                    skusByBarcode.computeIfAbsent(row.getBarcode(), key -> new HashSet<>()).add(entry.getKey());
                }
            }
        }
        for (Map.Entry<SkuKey, List<ProductImportRow>> entry : groupedRows.entrySet()) {
            for (ProductImportRow row : entry.getValue()) {
                Set<SkuKey> skuKeys = skusByBarcode.get(row.getBarcode());
                if (skuKeys != null && skuKeys.size() > 1) {
                    rowErrors.putIfAbsent(row, "条码不能属于不同 SKU：" + row.getBarcode());
                }
            }
        }
    }

    private Set<ProductKey> findExistingProducts(String tenantId, Set<SkuKey> skuKeys) {
        List<ProductKey> productKeys = skuKeys.stream().map(SkuKey::product).distinct().toList();
        LambdaQueryWrapper<Product> query = new LambdaQueryWrapper<Product>()
            .eq(Product::getTenantId, tenantId)
            .and(wrapper -> {
                for (ProductKey key : productKeys) {
                    wrapper.or(condition -> condition.eq(Product::getBrand, key.brand()).eq(Product::getCode, key.code()));
                }
            });
        Set<ProductKey> result = new HashSet<>();
        for (Product product : productMapper.selectList(query)) {
            result.add(new ProductKey(tenantId, product.getBrand(), product.getCode()));
        }
        return result;
    }

    private Set<String> findExistingBarcodes(String tenantId, List<ProductImportRow> rows) {
        Set<String> values = new HashSet<>();
        for (ProductImportRow row : rows) {
            if (StringUtils.isNotBlank(row.getBarcode())) {
                values.add(row.getBarcode());
            }
        }
        if (values.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(skuBarcodeMapper.selectList(new LambdaQueryWrapper<SkuBarcode>()
            .eq(SkuBarcode::getTenantId, tenantId)
            .in(SkuBarcode::getBarcode, values)).stream().map(SkuBarcode::getBarcode).toList());
    }

    private String validateRequired(ProductImportRow row) {
        if (StringUtils.isBlank(row.getBrand())) {
            return "品牌不能为空";
        }
        if (StringUtils.isBlank(row.getCode())) {
            return "货号不能为空";
        }
        if (StringUtils.isBlank(row.getName())) {
            return "品名不能为空";
        }
        if (StringUtils.isBlank(row.getColorName())) {
            return "颜色不能为空";
        }
        if (StringUtils.isBlank(row.getSizeName())) {
            return "尺码不能为空";
        }
        if (StringUtils.isBlank(row.getBarcode())) {
            return "条码不能为空";
        }
        return null;
    }

    private String validateRow(ProductImportRow row) {
        String requiredError = validateRequired(row);
        if (requiredError != null) {
            return requiredError;
        }
        String lengthError = validateLengths(row);
        if (lengthError != null) {
            return lengthError;
        }
        return validatePrice(row.getRetailPrice());
    }

    private String validateLengths(ProductImportRow row) {
        if (exceeds(row.getBrand(), 64)) {
            return "品牌长度不能超过64个字符";
        }
        if (exceeds(row.getCode(), 64)) {
            return "货号长度不能超过64个字符";
        }
        if (exceeds(row.getName(), 128)) {
            return "品名长度不能超过128个字符";
        }
        if (exceeds(row.getColorName(), 32)) {
            return "颜色长度不能超过32个字符";
        }
        if (exceeds(row.getSizeName(), 32)) {
            return "尺码长度不能超过32个字符";
        }
        if (exceeds(row.getBarcode(), 64)) {
            return "条码长度不能超过64个字符";
        }
        if (exceeds(row.getCategory(), 64)) {
            return "大类长度不能超过64个字符";
        }
        if (exceeds(row.getSubcategory(), 64)) {
            return "小类长度不能超过64个字符";
        }
        if (exceeds(row.getYear(), 16)) {
            return "年份长度不能超过16个字符";
        }
        if (exceeds(row.getSeason(), 16)) {
            return "季节长度不能超过16个字符";
        }
        if (exceeds(row.getSeries(), 64)) {
            return "系列长度不能超过64个字符";
        }
        if (exceeds(row.getWave(), 64)) {
            return "波段长度不能超过64个字符";
        }
        if (exceeds(row.getFabric(), 128)) {
            return "面料长度不能超过128个字符";
        }
        return null;
    }

    private boolean exceeds(String value, int limit) {
        return value.length() > limit;
    }

    private String validatePrice(String value) {
        if (StringUtils.isBlank(value)) {
            return null;
        }
        try {
            BigDecimal price = new BigDecimal(value);
            if (price.signum() < 0 || price.scale() > 2 || price.precision() - price.scale() > 10) {
                return "吊牌价必须为非负数、最多两位小数且不超过9999999999.99";
            }
            return null;
        } catch (NumberFormatException exception) {
            return "吊牌价格式不正确";
        }
    }

    private Product insertProduct(SkuGroup group) {
        ProductKey key = group.key().product();
        ProductImportRow first = group.rows().get(0);
        Product product = new Product();
        product.setTenantId(key.tenantId());
        product.setBrand(key.brand());
        product.setCode(key.code());
        product.setName(first.getName());
        product.setRetailPrice(parsePrice(first.getRetailPrice()));
        product.setCategory(first.getCategory());
        product.setSubcategory(first.getSubcategory());
        product.setYear(first.getYear());
        product.setSeason(first.getSeason());
        product.setSeries(first.getSeries());
        product.setWave(first.getWave());
        product.setFabric(first.getFabric());
        product.setGender("");
        product.setSupplier("");
        product.setSource("excel");
        product.setStatus("0");
        product.setCreateTime(LocalDateTime.now());
        productMapper.insert(product);
        return product;
    }

    private ProductSku insertSku(Product product, SkuKey key) {
        ProductSku sku = new ProductSku();
        sku.setTenantId(product.getTenantId());
        sku.setProductId(product.getId());
        sku.setColorCode(key.color());
        sku.setColorName(key.color());
        sku.setSizeCode(key.size());
        sku.setSizeName(key.size());
        String skuCode = product.getCode() + key.color() + key.size();
        sku.setSkuCode(skuCode.substring(0, Math.min(64, skuCode.length())));
        sku.setStatus("0");
        sku.setCreateTime(LocalDateTime.now());
        productSkuMapper.insert(sku);
        return sku;
    }

    private void insertBarcodes(ProductSku sku, List<ProductImportRow> rows) {
        for (int index = 0; index < rows.size(); index++) {
            SkuBarcode barcode = new SkuBarcode();
            barcode.setTenantId(sku.getTenantId());
            barcode.setSkuId(sku.getId());
            barcode.setBarcode(rows.get(index).getBarcode());
            barcode.setBarcodeType("code128");
            barcode.setIsPrimary(index == 0 ? "1" : "0");
            barcode.setCreateTime(LocalDateTime.now());
            skuBarcodeMapper.insert(barcode);
        }
    }

    private BigDecimal parsePrice(String value) {
        if (StringUtils.isBlank(value)) {
            return BigDecimal.ZERO.setScale(2);
        }
        return new BigDecimal(value).setScale(2);
    }

    private void normalize(ProductImportRow row) {
        row.setBrand(StringUtils.trimToEmpty(row.getBrand()));
        row.setCode(StringUtils.trimToEmpty(row.getCode()));
        row.setName(StringUtils.trimToEmpty(row.getName()));
        row.setColorName(StringUtils.trimToEmpty(row.getColorName()));
        row.setSizeName(StringUtils.trimToEmpty(row.getSizeName()));
        row.setBarcode(StringUtils.trimToEmpty(row.getBarcode()));
        row.setRetailPrice(StringUtils.trimToEmpty(row.getRetailPrice()));
        row.setCategory(StringUtils.trimToEmpty(row.getCategory()));
        row.setSubcategory(StringUtils.trimToEmpty(row.getSubcategory()));
        row.setYear(StringUtils.trimToEmpty(row.getYear()));
        row.setSeason(StringUtils.trimToEmpty(row.getSeason()));
        row.setSeries(StringUtils.trimToEmpty(row.getSeries()));
        row.setWave(StringUtils.trimToEmpty(row.getWave()));
        row.setFabric(StringUtils.trimToEmpty(row.getFabric()));
    }

    private static String comparablePrice(String value) {
        if (StringUtils.isBlank(value)) {
            return "0";
        }
        try {
            return new BigDecimal(value).stripTrailingZeros().toPlainString();
        } catch (NumberFormatException exception) {
            return value;
        }
    }

    private record RowSignature(String brand, String code, String name, String color, String size, String barcode,
                                String retailPrice, String category, String subcategory, String year, String season,
                                String series, String wave, String fabric) {
        private static RowSignature from(ProductImportRow row) {
            return new RowSignature(row.getBrand(), row.getCode(), row.getName(), row.getColorName(), row.getSizeName(),
                row.getBarcode(), row.getRetailPrice(), row.getCategory(), row.getSubcategory(), row.getYear(),
                row.getSeason(), row.getSeries(), row.getWave(), row.getFabric());
        }
    }

    private record ProductAttributes(String name, String retailPrice, String category, String subcategory, String year,
                                     String season, String series, String wave, String fabric) {
        private static ProductAttributes from(ProductImportRow row) {
            return new ProductAttributes(row.getName(), comparablePrice(row.getRetailPrice()), row.getCategory(),
                row.getSubcategory(), row.getYear(), row.getSeason(), row.getSeries(), row.getWave(), row.getFabric());
        }
    }

    private record ProductKey(String tenantId, String brand, String code) {
    }

    private record SkuKey(ProductKey product, String color, String size) {
    }

    private record SkuGroup(SkuKey key, List<ProductImportRow> rows) {
    }
}
