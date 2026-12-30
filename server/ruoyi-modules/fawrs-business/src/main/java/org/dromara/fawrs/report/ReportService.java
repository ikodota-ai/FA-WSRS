package org.dromara.fawrs.report;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.domain.SaleOrderSalesperson;
import org.dromara.fawrs.sales.mapper.SaleOrderItemMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderSalespersonMapper;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 批发商销售报表（趋势/排行/占比；MySQL 5.7 兼容：GROUP BY + 应用层聚合）
 * 统一口径：净件数 = total_qty - returned_qty，作废单不计
 */
@Service
@RequiredArgsConstructor
public class ReportService {

    private static final int MAX_RANGE_DAYS = 93;
    private static final int SHARE_TOP = 5;

    private final SaleOrderMapper saleOrderMapper;
    private final SaleOrderItemMapper saleOrderItemMapper;
    private final SaleOrderSalespersonMapper saleOrderSalespersonMapper;
    private final StoreMapper storeMapper;
    private final UserScopeService userScopeService;

    /**
     * 日期范围校验（默认近7天；最大93天防慢查询）
     */
    public record Range(LocalDate start, LocalDate end) {
    }

    private Range range(LocalDate start, LocalDate end) {
        LocalDate realEnd = end == null ? LocalDate.now() : end;
        LocalDate realStart = start == null ? realEnd.minusDays(6) : start;
        if (realStart.isAfter(realEnd)) {
            throw new ServiceException("开始日期不能晚于结束日期");
        }
        if (realStart.isBefore(realEnd.minusDays(MAX_RANGE_DAYS - 1))) {
            throw new ServiceException("查询范围不能超过 " + MAX_RANGE_DAYS + " 天");
        }
        return new Range(realStart, realEnd);
    }

    /**
     * 按日趋势（缺失日期补零，前端折线图直接用）
     */
    public List<Map<String, Object>> trend(LocalDate start, LocalDate end) {
        Range range = range(start, end);
        QueryWrapper<SaleOrder> qw = new QueryWrapper<SaleOrder>()
            .select("biz_date AS bizDate",
                "COUNT(*) AS orderCount",
                "SUM(total_qty - returned_qty) AS netQty",
                "IFNULL(SUM(total_amount),0) AS totalAmount")
            .between("biz_date", range.start(), range.end())
            .ne("status", "voided")
            .groupBy("biz_date")
            .orderByAsc("biz_date");
        userScopeService.applyStoreQuery(qw, "merchant_id", "store_id", userScopeService.current());
        List<Map<String, Object>> rows = saleOrderMapper.selectMaps(qw);
        Map<String, Map<String, Object>> byDate = rows.stream()
            .collect(Collectors.toMap(row -> row.get("bizDate").toString(), Function.identity()));
        List<Map<String, Object>> result = new ArrayList<>();
        for (LocalDate day = range.start(); !day.isAfter(range.end()); day = day.plusDays(1)) {
            Map<String, Object> hit = byDate.get(day.toString());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("bizDate", day.toString());
            item.put("orderCount", hit == null ? 0 : hit.get("orderCount"));
            item.put("netQty", hit == null ? 0 : hit.get("netQty"));
            item.put("totalAmount", hit == null ? BigDecimal.ZERO : hit.get("totalAmount"));
            result.add(item);
        }
        return result;
    }

    /**
     * 排行（store门店 / product商品 / salesperson营业员），含占比百分比
     */
    public List<Map<String, Object>> rank(String dimension, LocalDate start, LocalDate end) {
        Range range = range(start, end);
        List<Map<String, Object>> rows = switch (StringUtils.blankToDefault(dimension, "store")) {
            case "store" -> storeRank(range);
            case "product" -> productRank(range);
            case "salesperson" -> salespersonRank(range);
            default -> throw new ServiceException("不支持的排行维度：" + dimension);
        };
        long totalNet = rows.stream().mapToLong(row -> ((Number) row.get("netQty")).longValue()).sum();
        for (Map<String, Object> row : rows) {
            long net = ((Number) row.get("netQty")).longValue();
            row.put("percent", totalNet == 0 ? "0.00"
                : BigDecimal.valueOf(net * 100.0 / totalNet).setScale(2, RoundingMode.HALF_UP).toPlainString());
        }
        return rows;
    }

    private List<Map<String, Object>> storeRank(Range range) {
        Map<Long, Store> storeMap = storeMapper.selectList(new LambdaQueryWrapper<Store>()
                .eq(Store::getOrgType, Store.ORG_STORE))
            .stream().collect(Collectors.toMap(Store::getId, Function.identity()));
        QueryWrapper<SaleOrder> qw = new QueryWrapper<SaleOrder>()
            .select("store_id AS storeId",
                "COUNT(*) AS orderCount",
                "SUM(total_qty - returned_qty) AS netQty",
                "IFNULL(SUM(total_amount),0) AS totalAmount")
            .between("biz_date", range.start(), range.end())
            .ne("status", "voided")
            .eq("business_channel", "STORE")
            .groupBy("store_id");
        userScopeService.applyStoreQuery(qw, "merchant_id", "store_id", userScopeService.current());
        List<Map<String, Object>> rows = saleOrderMapper.selectMaps(qw);
        return rows.stream()
            .map(row -> {
                Store store = storeMap.get(((Number) row.get("storeId")).longValue());
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", store == null ? "未知门店" : store.getName());
                item.put("orderCount", row.get("orderCount"));
                item.put("netQty", row.get("netQty"));
                item.put("totalAmount", row.get("totalAmount"));
                return item;
            })
            .sorted(Comparator.comparingLong(row -> -((Number) row.get("netQty")).longValue()))
            .toList();
    }

    private List<Map<String, Object>> productRank(Range range) {
        List<SaleOrderItem> items = itemsInRange(range);
        Map<String, long[]> qtyByProduct = new HashMap<>();
        Map<String, String> nameByProduct = new HashMap<>();
        Map<String, BigDecimal> amountByProduct = new HashMap<>();
        for (SaleOrderItem item : items) {
            String code = StringUtils.blankToDefault(item.getProductCode(), "未知");
            int net = (item.getQty() == null ? 0 : item.getQty()) - (item.getReturnedQty() == null ? 0 : item.getReturnedQty());
            qtyByProduct.computeIfAbsent(code, key -> new long[1])[0] += net;
            nameByProduct.putIfAbsent(code, StringUtils.blankToDefault(item.getProductName(), "未知商品"));
            amountByProduct.merge(code, item.getAmount() == null ? BigDecimal.ZERO : item.getAmount(), BigDecimal::add);
        }
        return qtyByProduct.entrySet().stream()
            .sorted(Map.Entry.<String, long[]>comparingByValue(Comparator.comparingLong(arr -> arr[0])).reversed())
            .map(entry -> {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", nameByProduct.get(entry.getKey()) + "（" + entry.getKey() + "）");
                item.put("netQty", entry.getValue()[0]);
                item.put("totalAmount", amountByProduct.get(entry.getKey()));
                return item;
            })
            .toList();
    }

    /**
     * 营业员排行（归属制：一单多营业员时该单净件数全额计入每位归属人）
     */
    private List<Map<String, Object>> salespersonRank(Range range) {
        List<SaleOrder> orders = ordersInRange(range);
        if (orders.isEmpty()) {
            return List.of();
        }
        Map<Long, SaleOrder> orderMap = orders.stream().collect(Collectors.toMap(SaleOrder::getId, Function.identity()));
        List<SaleOrderSalesperson> links = saleOrderSalespersonMapper.selectList(new LambdaQueryWrapper<SaleOrderSalesperson>()
            .in(SaleOrderSalesperson::getOrderId, orderMap.keySet()));
        Map<String, long[]> qtyByName = new HashMap<>();
        Map<String, long[]> countByName = new HashMap<>();
        for (SaleOrderSalesperson link : links) {
            SaleOrder order = orderMap.get(link.getOrderId());
            if (order == null) {
                continue;
            }
            String name = StringUtils.blankToDefault(link.getSalespersonName(), "未知");
            long net = (order.getTotalQty() == null ? 0 : order.getTotalQty())
                - (order.getReturnedQty() == null ? 0 : order.getReturnedQty());
            qtyByName.computeIfAbsent(name, key -> new long[1])[0] += net;
            countByName.computeIfAbsent(name, key -> new long[1])[0] += 1;
        }
        return qtyByName.entrySet().stream()
            .sorted(Map.Entry.<String, long[]>comparingByValue(Comparator.comparingLong(arr -> arr[0])).reversed())
            .map(entry -> {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", entry.getKey());
                item.put("orderCount", countByName.get(entry.getKey())[0]);
                item.put("netQty", entry.getValue()[0]);
                return item;
            })
            .toList();
    }

    /**
     * 占比（TOP N + 其他合并；dimension: store/product）
     */
    public List<Map<String, Object>> share(String dimension, LocalDate start, LocalDate end) {
        List<Map<String, Object>> ranked = rank(dimension, start, end);
        if (ranked.size() <= SHARE_TOP) {
            return ranked;
        }
        List<Map<String, Object>> top = new ArrayList<>(ranked.subList(0, SHARE_TOP));
        long otherQty = ranked.stream().skip(SHARE_TOP).mapToLong(row -> ((Number) row.get("netQty")).longValue()).sum();
        BigDecimal otherAmount = ranked.stream().skip(SHARE_TOP)
            .map(row -> row.get("totalAmount") == null ? BigDecimal.ZERO : new BigDecimal(row.get("totalAmount").toString()))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        long totalNet = ranked.stream().mapToLong(row -> ((Number) row.get("netQty")).longValue()).sum();
        Map<String, Object> other = new LinkedHashMap<>();
        other.put("name", "其他");
        other.put("netQty", otherQty);
        other.put("totalAmount", otherAmount);
        other.put("percent", totalNet == 0 ? "0.00"
            : BigDecimal.valueOf(otherQty * 100.0 / totalNet).setScale(2, RoundingMode.HALF_UP).toPlainString());
        top.add(other);
        return top;
    }

    /**
     * 销售单导出（FastExcel；最多 5000 行防内存溢出）
     */
    public List<SaleOrderExportVo> exportOrders(LocalDate start, LocalDate end) {
        Range range = range(start, end);
        Map<Long, Store> storeMap = storeMapper.selectList(new LambdaQueryWrapper<>())
            .stream().collect(Collectors.toMap(Store::getId, Function.identity()));
        LambdaQueryWrapper<SaleOrder> exportWrapper = new LambdaQueryWrapper<SaleOrder>()
            .between(SaleOrder::getBizDate, range.start(), range.end())
            .orderByAsc(SaleOrder::getBizDate)
            .orderByAsc(SaleOrder::getId)
            .last("limit 5000");
        userScopeService.applyStoreQuery(exportWrapper, SaleOrder::getMerchantId, SaleOrder::getStoreId, userScopeService.current());
        List<SaleOrder> orders = saleOrderMapper.selectList(exportWrapper);
        return orders.stream().map(order -> {
            SaleOrderExportVo vo = new SaleOrderExportVo();
            Store store = storeMap.get(order.getStoreId());
            vo.setOrderNo(order.getOrderNo());
            vo.setStoreName(store == null ? "未知门店" : store.getName());
            vo.setBizDate(order.getBizDate() == null ? "" : order.getBizDate().toString());
            vo.setStatus(statusLabel(order.getStatus()));
            vo.setSource("ocr".equals(order.getSource()) ? "OCR识别" : "扫码");
            vo.setTotalQty(order.getTotalQty());
            vo.setReturnedQty(order.getReturnedQty());
            vo.setNetQty((order.getTotalQty() == null ? 0 : order.getTotalQty())
                - (order.getReturnedQty() == null ? 0 : order.getReturnedQty()));
            vo.setTotalAmount(order.getTotalAmount());
            vo.setCreateTime(order.getCreateTime() == null ? "" : order.getCreateTime().toString().replace('T', ' '));
            return vo;
        }).toList();
    }

    private String statusLabel(String status) {
        return switch (StringUtils.blankToDefault(status, "")) {
            case "submitted" -> "已提交";
            case "partial_returned" -> "部分退货";
            case "voided" -> "已作废";
            default -> status;
        };
    }

    private List<SaleOrder> ordersInRange(Range range) {
        LambdaQueryWrapper<SaleOrder> wrapper = new LambdaQueryWrapper<SaleOrder>()
            .between(SaleOrder::getBizDate, range.start(), range.end())
            .ne(SaleOrder::getStatus, "voided");
        userScopeService.applyStoreQuery(wrapper, SaleOrder::getMerchantId, SaleOrder::getStoreId, userScopeService.current());
        return saleOrderMapper.selectList(wrapper);
    }

    private List<SaleOrderItem> itemsInRange(Range range) {
        List<Long> orderIds = ordersInRange(range).stream().map(SaleOrder::getId).toList();
        if (orderIds.isEmpty()) {
            return List.of();
        }
        return saleOrderItemMapper.selectList(new LambdaQueryWrapper<SaleOrderItem>()
            .in(SaleOrderItem::getOrderId, orderIds));
    }
}
