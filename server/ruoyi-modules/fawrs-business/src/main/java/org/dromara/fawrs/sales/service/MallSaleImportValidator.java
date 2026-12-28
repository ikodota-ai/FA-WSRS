package org.dromara.fawrs.sales.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.service.QrcodeSignService;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.dto.MallSaleImportRow;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 商城补报整批预检。任何业务错误都由导入服务落错误行，writer 不会被调用。
 */
@Service
@RequiredArgsConstructor
public class MallSaleImportValidator {

    private static final List<DateTimeFormatter> TIME_FORMATTERS = List.of(
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));

    private final StoreMapper storeMapper;
    private final SalespersonMapper salespersonMapper;
    private final QrcodeUniqueCodeMapper codeMapper;
    private final QrcodeSignService signService;
    private final SaleOrderMapper saleOrderMapper;

    public Outcome validate(String tenantId, String mchId, List<MallSaleImportRow> rows,
                            LocalDateTime importTime) {
        List<Issue> issues = new ArrayList<>();
        Map<String, List<MallSaleImportRow>> rowsByOrder = new LinkedHashMap<>();
        for (MallSaleImportRow row : rows) {
            String orderNo = StringUtils.trimToNull(row.getExternalOrderNo());
            if (orderNo == null) {
                issues.add(issue(row, "外部订单号不能为空"));
            } else if (orderNo.length() > 80) {
                issues.add(issue(row, "外部订单号不能超过80个字符"));
            } else {
                row.setExternalOrderNo(orderNo);
                rowsByOrder.computeIfAbsent(orderNo, key -> new ArrayList<>()).add(row);
            }
            if (StringUtils.isBlank(row.getTraceCode())) {
                issues.add(issue(row, "溯源码URL或码值不能为空"));
            }
        }

        List<OrderGroup> groups = new ArrayList<>();
        Map<String, Integer> firstRowByCode = new HashMap<>();
        for (Map.Entry<String, List<MallSaleImportRow>> entry : rowsByOrder.entrySet()) {
            String orderNo = entry.getKey();
            List<MallSaleImportRow> orderRows = entry.getValue();
            String payloadHash = MallSalePayloadHasher.hash(orderRows);
            SaleOrder existing = findExisting(tenantId, mchId, orderNo);
            if (existing != null) {
                if (Objects.equals(existing.getExternalPayloadHash(), payloadHash)) {
                    groups.add(new OrderGroup(orderNo, payloadHash, orderRows, null, null,
                        existing.getExternalSaleTime(), true));
                } else {
                    orderRows.forEach(row -> issues.add(issue(row,
                        "外部订单号已存在，但订单内容与已导入订单不一致，禁止覆盖")));
                }
                continue;
            }

            int issueStart = issues.size();
            Location location = validateLocation(tenantId, orderRows, issues);
            TimeValue timeValue = validateSaleTime(orderRows, issues);
            for (MallSaleImportRow row : orderRows) {
                validateCode(tenantId, row, firstRowByCode, issues);
            }
            if (issues.size() == issueStart && location != null && timeValue != null) {
                LocalDateTime saleTime = timeValue.specified() ? timeValue.value() : importTime;
                groups.add(new OrderGroup(orderNo, payloadHash, orderRows, location.store(),
                    location.salesperson(), saleTime, false));
            }
        }
        return new Outcome(groups, issues);
    }

    private SaleOrder findExisting(String tenantId, String mchId, String orderNo) {
        return saleOrderMapper.selectOne(new LambdaQueryWrapper<SaleOrder>()
            .eq(SaleOrder::getTenantId, tenantId)
            .eq(SaleOrder::getExternalMchId, mchId)
            .eq(SaleOrder::getExternalOrderNo, orderNo)
            .last("limit 1"));
    }

    private Location validateLocation(String tenantId, List<MallSaleImportRow> rows, List<Issue> issues) {
        Set<String> staffKeys = normalizedValues(rows, MallSaleImportRow::getSalespersonKey);
        Set<String> storeCodes = normalizedValues(rows, MallSaleImportRow::getStoreCode);
        if (staffKeys.size() > 1) {
            rows.forEach(row -> issues.add(issue(row, "同一外部订单只能填写一个归属店员")));
            return null;
        }
        if (storeCodes.size() > 1) {
            rows.forEach(row -> issues.add(issue(row, "同一外部订单只能填写一个门店编码")));
            return null;
        }

        String staffKey = staffKeys.stream().findFirst().orElse(null);
        String storeCode = storeCodes.stream().findFirst().orElse(null);
        Salesperson staff = null;
        Store store;
        if (staffKey != null) {
            staff = resolveSalesperson(tenantId, staffKey);
            if (staff == null) {
                rows.forEach(row -> issues.add(issue(row, "店员不存在、已停用或姓名重复，请改用店员ID或商城分销员ID")));
                return null;
            }
            store = storeMapper.selectById(staff.getStoreId());
            if (store == null || !Objects.equals(store.getTenantId(), tenantId)) {
                rows.forEach(row -> issues.add(issue(row, "归属店员所在门店不存在")));
                return null;
            }
            if (storeCode != null && !Objects.equals(store.getCode(), storeCode)) {
                rows.forEach(row -> issues.add(issue(row,
                    "门店编码与归属店员所属门店不一致：" + store.getCode())));
                return null;
            }
        } else {
            if (storeCode == null) {
                rows.forEach(row -> issues.add(issue(row, "未填写归属店员时，门店编码必填；系统不会使用默认店员")));
                return null;
            }
            store = storeMapper.selectOne(new LambdaQueryWrapper<Store>()
                .eq(Store::getTenantId, tenantId)
                .eq(Store::getCode, storeCode)
                .last("limit 1"));
            if (store == null) {
                rows.forEach(row -> issues.add(issue(row, "门店编码不存在：" + storeCode)));
                return null;
            }
        }
        if (!"0".equals(store.getStatus())) {
            rows.forEach(row -> issues.add(issue(row, "门店已停用：" + store.getCode())));
            return null;
        }
        return new Location(store, staff);
    }

    private Salesperson resolveSalesperson(String tenantId, String key) {
        Salesperson staff = null;
        if (key.matches("\\d+")) {
            try {
                staff = salespersonMapper.selectById(Long.parseLong(key));
            } catch (NumberFormatException exception) {
                return null;
            }
        } else {
            staff = salespersonMapper.selectOne(new LambdaQueryWrapper<Salesperson>()
                .eq(Salesperson::getTenantId, tenantId)
                .eq(Salesperson::getMallDistributionId, key)
                .last("limit 1"));
            if (staff == null) {
                List<Salesperson> nameMatches = salespersonMapper.selectList(
                    new LambdaQueryWrapper<Salesperson>()
                        .eq(Salesperson::getTenantId, tenantId)
                        .eq(Salesperson::getName, key));
                if (nameMatches.size() > 1) {
                    return null;
                }
                staff = nameMatches.isEmpty() ? null : nameMatches.get(0);
            }
        }
        if (staff == null || !Objects.equals(staff.getTenantId(), tenantId)
            || !"0".equals(staff.getStatus())) {
            return null;
        }
        return staff;
    }

    private TimeValue validateSaleTime(List<MallSaleImportRow> rows, List<Issue> issues) {
        Set<String> signatures = new HashSet<>();
        TimeValue first = null;
        boolean invalid = false;
        for (MallSaleImportRow row : rows) {
            String raw = StringUtils.trimToNull(row.getSaleTime());
            TimeValue value;
            try {
                value = parseTime(raw);
            } catch (DateTimeParseException exception) {
                issues.add(issue(row, "销售时间格式应为 yyyy-MM-dd HH:mm:ss、yyyy-MM-dd HH:mm 或 yyyy-MM-dd"));
                invalid = true;
                continue;
            }
            if (first == null) {
                first = value;
            }
            String signature = value.specified() + "|" + (value.value() == null ? "" : value.value());
            signatures.add(signature);
        }
        if (invalid) {
            return null;
        }
        if (signatures.size() > 1) {
            rows.forEach(row -> issues.add(issue(row, "同一外部订单的销售时间必须一致；留空也视为与其他行不同")));
            return null;
        }
        return first == null ? new TimeValue(false, null) : first;
    }

    private TimeValue parseTime(String raw) {
        if (raw == null) {
            return new TimeValue(false, null);
        }
        try {
            return new TimeValue(true, LocalDate.parse(raw).atStartOfDay());
        } catch (DateTimeParseException ignored) {
            for (DateTimeFormatter formatter : TIME_FORMATTERS) {
                try {
                    return new TimeValue(true, LocalDateTime.parse(raw, formatter));
                } catch (DateTimeParseException exception) {
                    // try next format
                }
            }
            throw new DateTimeParseException("无法解析销售时间", raw, 0);
        }
    }

    private void validateCode(String tenantId, MallSaleImportRow row, Map<String, Integer> firstRowByCode,
                              List<Issue> issues) {
        if (StringUtils.isBlank(row.getTraceCode())) {
            return;
        }
        MallSaleCodeParser.ParsedCode parsed;
        try {
            parsed = MallSaleCodeParser.parse(row.getTraceCode());
        } catch (ServiceException exception) {
            issues.add(issue(row, exception.getMessage()));
            return;
        }
        Integer firstRow = firstRowByCode.putIfAbsent(parsed.value(), row.getRowNumber());
        if (firstRow != null) {
            issues.add(issue(row, "溯源码在本次文件中重复，首次出现于第 " + firstRow + " 行"));
            return;
        }
        QrcodeUniqueCode code = codeMapper.selectOne(new LambdaQueryWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getUniqueValue, parsed.value())
            .last("limit 1"));
        if (code == null || !Objects.equals(code.getTenantId(), tenantId)) {
            issues.add(issue(row, "溯源码不存在或不属于当前企业：" + parsed.value()));
            return;
        }
        if (parsed.sign() != null && !signService.verify(tenantId, parsed.value(), code.getActivityId(), parsed.sign())) {
            issues.add(issue(row, "溯源码防伪签名不正确：" + parsed.value()));
            return;
        }
        if (!QrcodeUniqueCode.STATUS_UNREPORTED.equals(code.getStatus())) {
            String message = QrcodeUniqueCode.STATUS_CLAIMED.equals(code.getStatus())
                ? "溯源码已领奖，不能重复补报" : "溯源码已上报，不能重复补报";
            issues.add(issue(row, message + "：" + parsed.value()));
            return;
        }
        if (code.getSkuId() == null && StringUtils.isBlank(code.getBarcode())) {
            issues.add(issue(row, "溯源码未关联商品SKU或条码：" + parsed.value()));
            return;
        }
        row.setSkuId(code.getSkuId());
        row.setBarcode(code.getBarcode());
    }

    private Set<String> normalizedValues(List<MallSaleImportRow> rows,
                                         java.util.function.Function<MallSaleImportRow, String> getter) {
        Set<String> values = new HashSet<>();
        for (MallSaleImportRow row : rows) {
            String value = StringUtils.trimToNull(getter.apply(row));
            if (value != null) {
                values.add(value);
            }
        }
        return values;
    }

    private Issue issue(MallSaleImportRow row, String message) {
        return new Issue(row.getRowNumber(), row.getExternalOrderNo(),
            StringUtils.left(row.getTraceCode(), 512), message);
    }

    private record Location(Store store, Salesperson salesperson) {
    }

    private record TimeValue(boolean specified, LocalDateTime value) {
    }

    public record Issue(Integer rowNumber, String externalOrderNo, String traceCode, String message) {
    }

    public record OrderGroup(String orderNo, String payloadHash, List<MallSaleImportRow> rows,
                             Store store, Salesperson salesperson, LocalDateTime saleTime,
                             boolean duplicate) {
    }

    public record Outcome(List<OrderGroup> groups, List<Issue> issues) {
    }
}
