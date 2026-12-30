package org.dromara.fawrs.report;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.masterdata.domain.Product;
import org.dromara.fawrs.masterdata.domain.ProductSku;
import org.dromara.fawrs.masterdata.mapper.ProductMapper;
import org.dromara.fawrs.masterdata.mapper.ProductSkuMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.mapper.SaleOrderItemMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SkuSalesReportService {

    private static final int MAX_RANGE_DAYS = 92;
    private static final int ORDER_ID_BATCH_SIZE = 500;

    private final SaleOrderMapper saleOrderMapper;
    private final SaleOrderItemMapper saleOrderItemMapper;
    private final ProductSkuMapper productSkuMapper;
    private final ProductMapper productMapper;
    private final UserScopeService userScopeService;

    public ReportResult query(LocalDate startDate, LocalDate endDate, String channel,
                              String keyword, String brand, Long merchantId,
                              Long storeId, Long warehouseId) {
        Range range = range(startDate, endDate);
        String normalizedChannel = normalizeChannel(channel);
        LambdaQueryWrapper<SaleOrder> orderWrapper = new LambdaQueryWrapper<SaleOrder>()
            .between(SaleOrder::getBizDate, range.start(), range.end())
            .ne(SaleOrder::getStatus, "voided")
            .eq(normalizedChannel != null, SaleOrder::getBusinessChannel, normalizedChannel)
            .eq(merchantId != null, SaleOrder::getMerchantId, merchantId)
            .eq(storeId != null, SaleOrder::getStoreId, storeId)
            .eq(warehouseId != null, SaleOrder::getWarehouseId, warehouseId)
            .orderByAsc(SaleOrder::getId);
        userScopeService.applyStoreQuery(orderWrapper, SaleOrder::getMerchantId,
            SaleOrder::getStoreId, userScopeService.current());
        List<SaleOrder> orders = saleOrderMapper.selectList(orderWrapper);
        if (orders.isEmpty()) {
            return response(List.of(), Map.of(), range, normalizedChannel);
        }

        Map<Long, SaleOrder> orderById = orders.stream()
            .collect(Collectors.toMap(SaleOrder::getId, Function.identity()));
        List<SaleOrderItem> items = new ArrayList<>();
        List<Long> orderIds = new ArrayList<>(orderById.keySet());
        for (int from = 0; from < orderIds.size(); from += ORDER_ID_BATCH_SIZE) {
            int to = Math.min(orderIds.size(), from + ORDER_ID_BATCH_SIZE);
            items.addAll(saleOrderItemMapper.selectList(new LambdaQueryWrapper<SaleOrderItem>()
                .in(SaleOrderItem::getOrderId, orderIds.subList(from, to))));
        }

        Map<Long, String> brandBySku = loadBrands(items);
        Map<String, SkuAggregate> aggregates = new LinkedHashMap<>();
        Map<String, Integer> channelNetQty = new LinkedHashMap<>();
        for (SaleOrderItem item : items) {
            int saleQty = item.getQty() == null ? 0 : item.getQty();
            int returnedQty = item.getReturnedQty() == null ? 0 : item.getReturnedQty();
            int netQty = saleQty - returnedQty;
            SaleOrder order = orderById.get(item.getOrderId());
            if (order != null) {
                channelNetQty.merge(StringUtils.blankToDefault(order.getBusinessChannel(), "STORE"),
                    netQty, Integer::sum);
            }
            String key = item.getSkuId() != null ? "SKU:" + item.getSkuId()
                : "BC:" + StringUtils.blankToDefault(item.getBarcode(),
                    String.valueOf(item.getId()));
            SkuAggregate aggregate = aggregates.computeIfAbsent(key,
                ignored -> new SkuAggregate(item, brandBySku.get(item.getSkuId())));
            aggregate.saleQty += saleQty;
            aggregate.returnedQty += returnedQty;
        }

        String normalizedKeyword = StringUtils.trimToNull(keyword);
        String normalizedBrand = StringUtils.trimToNull(brand);
        List<SkuSalesRow> rows = aggregates.values().stream()
            .map(SkuAggregate::toRow)
            .filter(row -> normalizedKeyword == null || containsAny(row, normalizedKeyword))
            .filter(row -> normalizedBrand == null
                || row.brand() != null && row.brand().contains(normalizedBrand))
            .sorted(Comparator.comparingInt(SkuSalesRow::netQty).reversed()
                .thenComparing(SkuSalesRow::productCode, Comparator.nullsLast(String::compareTo))
                .thenComparing(SkuSalesRow::colorName, Comparator.nullsLast(String::compareTo))
                .thenComparing(SkuSalesRow::sizeName, Comparator.nullsLast(String::compareTo)))
            .toList();
        return response(rows, channelNetQty, range, normalizedChannel);
    }

    public List<SkuSalesExportVo> exportRows(List<SkuSalesRow> rows) {
        return rows.stream().map(row -> {
            SkuSalesExportVo vo = new SkuSalesExportVo();
            vo.setProductCode(row.productCode());
            vo.setProductName(row.productName());
            vo.setBrand(row.brand());
            vo.setColorName(row.colorName());
            vo.setSizeName(row.sizeName());
            vo.setBarcode(row.barcode());
            vo.setSaleQty(row.saleQty());
            vo.setReturnedQty(row.returnedQty());
            vo.setNetQty(row.netQty());
            return vo;
        }).toList();
    }

    public int totalNet(List<SkuSalesRow> rows) {
        return rows.stream().mapToInt(SkuSalesRow::netQty).sum();
    }

    public Map<String, Map<String, Integer>> matrix(List<SkuSalesRow> rows) {
        Map<String, Map<String, Integer>> result = new LinkedHashMap<>();
        for (SkuSalesRow row : rows) {
            String color = StringUtils.blankToDefault(row.colorName(), "均色");
            String size = StringUtils.blankToDefault(row.sizeName(), "均码");
            result.computeIfAbsent(color, ignored -> new LinkedHashMap<>())
                .merge(size, row.netQty(), Integer::sum);
        }
        return result;
    }

    private Map<Long, String> loadBrands(List<SaleOrderItem> items) {
        List<Long> skuIds = items.stream().map(SaleOrderItem::getSkuId)
            .filter(Objects::nonNull).distinct().toList();
        if (skuIds.isEmpty()) {
            return Map.of();
        }
        List<ProductSku> skus = productSkuMapper.selectList(new LambdaQueryWrapper<ProductSku>()
            .in(ProductSku::getId, skuIds));
        Map<Long, Long> productIdBySku = skus.stream()
            .collect(Collectors.toMap(ProductSku::getId, ProductSku::getProductId, (left, right) -> left));
        List<Long> productIds = productIdBySku.values().stream().filter(Objects::nonNull).distinct().toList();
        if (productIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Product> products = productMapper.selectList(new LambdaQueryWrapper<Product>()
                .in(Product::getId, productIds))
            .stream().collect(Collectors.toMap(Product::getId, Function.identity(), (left, right) -> left));
        Map<Long, String> result = new HashMap<>();
        productIdBySku.forEach((skuId, productId) -> {
            Product product = products.get(productId);
            if (product != null) {
                result.put(skuId, product.getBrand());
            }
        });
        return result;
    }

    private boolean containsAny(SkuSalesRow row, String keyword) {
        return StringUtils.contains(row.productCode(), keyword)
            || StringUtils.contains(row.productName(), keyword)
            || StringUtils.contains(row.barcode(), keyword)
            || StringUtils.contains(row.colorName(), keyword)
            || StringUtils.contains(row.sizeName(), keyword);
    }

    private ReportResult response(List<SkuSalesRow> rows, Map<String, Integer> channelNetQty,
                                  Range range, String channel) {
        return new ReportResult(rows, totalNet(rows), channelNetQty,
            range.start(), range.end(), channel);
    }

    private Range range(LocalDate startDate, LocalDate endDate) {
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        LocalDate start = startDate == null ? end.minusDays(29) : startDate;
        if (start.isAfter(end)) {
            throw new ServiceException("开始日期不能晚于结束日期");
        }
        if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_RANGE_DAYS) {
            throw new ServiceException("查询范围不能超过 92 天，请缩小日期范围");
        }
        return new Range(start, end);
    }

    private String normalizeChannel(String channel) {
        String value = StringUtils.trimToNull(channel);
        if (value == null) {
            return null;
        }
        value = value.toUpperCase();
        if (!List.of("STORE", "WAREHOUSE", "MALL").contains(value)) {
            throw new ServiceException("不支持的销售渠道：" + channel);
        }
        return value;
    }

    private record Range(LocalDate start, LocalDate end) {
    }

    public record ReportResult(List<SkuSalesRow> rows, int totalNet,
                               Map<String, Integer> channelNetQty,
                               LocalDate startDate, LocalDate endDate, String channel) {
    }

    private static final class SkuAggregate {
        private final String productCode;
        private final String productName;
        private final String colorName;
        private final String sizeName;
        private final String barcode;
        private final String brand;
        private int saleQty;
        private int returnedQty;

        private SkuAggregate(SaleOrderItem item, String brand) {
            this.productCode = item.getProductCode();
            this.productName = item.getProductName();
            this.colorName = item.getColorName();
            this.sizeName = item.getSizeName();
            this.barcode = item.getBarcode();
            this.brand = brand;
        }

        private SkuSalesRow toRow() {
            return new SkuSalesRow(productCode, productName, brand, colorName, sizeName, barcode,
                saleQty, returnedQty, saleQty - returnedQty);
        }
    }
}
