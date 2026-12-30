package org.dromara.fawrs.mall.service;

import cn.hutool.core.util.RandomUtil;
import cn.hutool.crypto.SecureUtil;
import cn.idev.excel.FastExcel;
import cn.idev.excel.context.AnalysisContext;
import cn.idev.excel.event.AnalysisEventListener;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.mall.domain.MallImportRow;
import org.dromara.fawrs.mall.domain.MallOrder;
import org.dromara.fawrs.mall.domain.MallOrderItem;
import org.dromara.fawrs.mall.dto.MallOrderExcelRow;
import org.dromara.fawrs.mall.dto.MallOrderImportResult;
import org.dromara.fawrs.mall.mapper.MallImportRowMapper;
import org.dromara.fawrs.mall.mapper.MallOrderItemMapper;
import org.dromara.fawrs.mall.mapper.MallOrderMapper;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.sales.domain.SaleImportBatch;
import org.dromara.fawrs.sales.mapper.SaleImportBatchMapper;
import org.dromara.system.domain.SysTenant;
import org.dromara.system.mapper.SysTenantMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class MallOrderImportService {

    public static final String BATCH_PREFIX = "MO";
    private static final int MAX_ROWS = 10000;
    private static final String[] HEADERS = {
        "外部订单号", "商品条码", "货号", "颜色", "尺码", "数量",
        "下单时间", "门店编码", "店员账号或分销员ID", "备注"
    };
    private static final List<DateTimeFormatter> TIME_FORMATTERS = List.of(
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));

    private final SaleImportBatchMapper batchMapper;
    private final MallOrderMapper orderMapper;
    private final MallOrderItemMapper itemMapper;
    private final MallImportRowMapper importRowMapper;
    private final SysTenantMapper tenantMapper;
    private final StoreMapper storeMapper;
    private final SalespersonMapper salespersonMapper;
    private final MallSkuMatcher skuMatcher;
    private final ObjectMapper objectMapper;

    @Transactional(rollbackFor = Exception.class)
    public MallOrderImportResult importExcel(InputStream inputStream, String fileName) {
        String tenantId = LoginHelper.getTenantId();
        String mchId = resolveMchId(tenantId);
        LocalDateTime now = LocalDateTime.now();
        SaleImportBatch batch = createBatch(tenantId, fileName, now);

        List<PreparedRow> prepared;
        try {
            List<MallOrderExcelRow> rows = readRows(inputStream);
            if (rows.isEmpty()) {
                throw new ServiceException("Excel 中没有订单数据");
            }
            batch.setTotalRows(rows.size());
            prepared = prepareRows(tenantId, rows);
        } catch (Exception exception) {
            log.warn("商城履约订单解析失败 batchId={}", batch.getId(), exception);
            String message = friendlyMessage(exception);
            batch.setStatus(SaleImportBatch.STATUS_FAILED);
            batch.setErrorMessage(StringUtils.left(message, 2000));
            batch.setUpdateTime(LocalDateTime.now());
            batchMapper.updateById(batch);
            MallOrderImportResult failed = result(batch);
            failed.setMessage(message);
            return failed;
        }

        ImportOutcome outcome = importRowsForTest(tenantId, mchId, batch, prepared,
            LoginHelper.getUserId());
        boolean hasOrder = outcome.newOrderCount() > 0 || outcome.duplicateCount() > 0;
        batch.setStatus(outcome.errorCount() > 0 && !hasOrder
            ? SaleImportBatch.STATUS_FAILED : SaleImportBatch.STATUS_SUCCESS);
        batch.setErrorMessage(outcome.errorCount() > 0
            ? StringUtils.left("有 " + outcome.errorCount() + " 行错误，未生成对应履约单", 2000) : null);
        batch.setUpdateTime(LocalDateTime.now());
        batchMapper.updateById(batch);

        MallOrderImportResult result = result(batch);
        result.setMessage(buildMessage(outcome, batch));
        return result;
    }

    ImportOutcome importRowsForTest(String tenantId, String mchId, SaleImportBatch batch,
                                    List<PreparedRow> rows, Long operatorId) {
        LocalDateTime now = LocalDateTime.now();
        Map<String, List<PreparedRow>> groups = groupByOrder(rows);
        int newOrders = 0;
        int duplicates = 0;
        int errors = 0;
        int skippedRows = 0;
        int skippedQuantity = 0;

        for (List<PreparedRow> group : groups.values()) {
            String orderNo = group.get(0).externalOrderNo();
            boolean orderHasError = group.stream().anyMatch(row -> row.error() != null);
            MallOrder existing = orderHasError || StringUtils.isBlank(orderNo)
                ? null : findOrder(tenantId, mchId, orderNo);
            if (existing != null) {
                duplicates++;
            } else if (!orderHasError && group.stream().anyMatch(row -> row.match() != null && row.match().found())) {
                createNewOrder(tenantId, mchId, batch.getId(), operatorId, now, orderNo, group);
                newOrders++;
            }

            for (PreparedRow row : group) {
                boolean matched = row.match() != null && row.match().found();
                String status;
                String message;
                if (row.error() != null) {
                    status = MallImportRow.RESULT_ERROR;
                    message = row.error();
                } else if (!matched) {
                    status = MallImportRow.RESULT_SKIPPED_NO_SKU;
                    message = row.match() == null ? "FA 无此商品/SKU" : row.match().reason();
                } else if (orderHasError) {
                    status = MallImportRow.RESULT_ERROR;
                    message = "同一订单存在错误行，整单未写入；请修正后重新导入";
                } else if (existing != null) {
                    status = MallImportRow.RESULT_IMPORTED;
                    message = "订单已存在，本次幂等跳过；变更请使用订单调整功能";
                } else {
                    status = MallImportRow.RESULT_IMPORTED;
                    message = "已生成履约单";
                }
                if (MallImportRow.RESULT_ERROR.equals(status)) {
                    errors++;
                } else if (MallImportRow.RESULT_SKIPPED_NO_SKU.equals(status)) {
                    skippedRows++;
                    skippedQuantity += Math.max(row.qty(), 0);
                }
                saveImportRow(tenantId, batch.getId(), row, status, message, now);
            }
        }

        batch.setOrderCount(newOrders);
        batch.setDuplicateCount(duplicates);
        batch.setErrorCount(errors);
        batch.setSkippedRows(skippedRows);
        batch.setSkippedQuantity(skippedQuantity);
        return new ImportOutcome(newOrders, duplicates, errors, skippedRows, skippedQuantity);
    }

    @Transactional(rollbackFor = Exception.class)
    public int reprocessSkipped(Long batchId) {
        String tenantId = LoginHelper.getTenantId();
        String mchId = resolveMchId(tenantId);
        SaleImportBatch batch = getBatch(tenantId, batchId);
        return reprocessSkippedForTest(tenantId, mchId, batch, LoginHelper.getUserId());
    }

    int reprocessSkippedForTest(String tenantId, String mchId, SaleImportBatch batch, Long operatorId) {
        List<MallImportRow> rows = importRowMapper.selectList(new LambdaQueryWrapper<MallImportRow>()
            .eq(MallImportRow::getTenantId, tenantId)
            .eq(MallImportRow::getBatchId, batch.getId())
            .eq(MallImportRow::getResultStatus, MallImportRow.RESULT_SKIPPED_NO_SKU)
            .isNull(MallImportRow::getReprocessedTime)
            .orderByAsc(MallImportRow::getRowNo));
        LocalDateTime now = LocalDateTime.now();
        int processed = 0;
        List<MallImportRow> missingOrderRows = new ArrayList<>();
        List<MallOrderExcelRow> missingSources = new ArrayList<>();

        for (MallImportRow row : rows) {
            MallOrder order = findOrder(tenantId, mchId, row.getExternalOrderNo());
            if (order == null) {
                missingOrderRows.add(row);
                missingSources.add(toExcelRow(row));
                continue;
            }
            if (!MallOrder.STATUS_PENDING.equals(order.getStatus())
                && !MallOrder.STATUS_PARTIAL.equals(order.getStatus())
                && !MallOrder.STATUS_SHIPPED.equals(order.getStatus())) {
                continue;
            }
            MallSkuMatcher.Match match = skuMatcher.match(tenantId, row.getRawBarcode(),
                row.getRawProductCode(), row.getRawColorName(), row.getRawSizeName());
            if (!match.found()) {
                continue;
            }
            int qty = row.getRawQty() == null ? 0 : row.getRawQty();
            if (qty <= 0) {
                continue;
            }
            addQuantityToOrder(tenantId, order, match, qty, now);
            markReprocessed(row, operatorId, now, "已补录 " + qty + " 件到已有履约单");
            importRowMapper.updateById(row);
            processed++;
        }

        if (!missingSources.isEmpty()) {
            List<PreparedRow> prepared = prepareRows(tenantId, missingSources);
            Map<Integer, MallImportRow> sourceRows = new LinkedHashMap<>();
            for (MallImportRow row : missingOrderRows) {
                sourceRows.put(row.getRowNo(), row);
            }
            for (List<PreparedRow> group : groupByOrder(prepared).values()) {
                if (group.stream().anyMatch(row -> row.error() != null)
                    || group.stream().noneMatch(row -> row.match() != null && row.match().found())) {
                    continue;
                }
                String orderNo = group.get(0).externalOrderNo();
                MallOrder existing = findOrder(tenantId, mchId, orderNo);
                if (existing != null) {
                    continue;
                }
                createNewOrder(tenantId, mchId, batch.getId(), operatorId, now, orderNo, group);
                for (PreparedRow preparedRow : group) {
                    MallImportRow row = sourceRows.get(preparedRow.rowNo());
                    if (row != null) {
                        markReprocessed(row, operatorId, now, "已补建履约单");
                        importRowMapper.updateById(row);
                        processed++;
                    }
                }
            }
        }
        return processed;
    }

    public TableDataInfo<SaleImportBatch> pageBatches(PageQuery pageQuery) {
        Page<SaleImportBatch> page = batchMapper.selectPage(pageQuery.build(),
            new LambdaQueryWrapper<SaleImportBatch>()
                .eq(SaleImportBatch::getTenantId, LoginHelper.getTenantId())
                .likeRight(SaleImportBatch::getBatchNo, BATCH_PREFIX)
                .orderByDesc(SaleImportBatch::getId));
        return TableDataInfo.build(page);
    }

    public Map<String, Object> batchDetail(Long batchId) {
        String tenantId = LoginHelper.getTenantId();
        SaleImportBatch batch = getBatch(tenantId, batchId);
        List<MallImportRow> rows = importRowMapper.selectList(new LambdaQueryWrapper<MallImportRow>()
            .eq(MallImportRow::getTenantId, tenantId)
            .eq(MallImportRow::getBatchId, batchId)
            .orderByAsc(MallImportRow::getRowNo)
            .orderByAsc(MallImportRow::getId));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("batch", batch);
        result.put("rows", rows);
        return result;
    }

    public void downloadTemplate(OutputStream outputStream) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("商城履约订单");
            Row header = sheet.createRow(0);
            CellStyle textStyle = workbook.createCellStyle();
            textStyle.setDataFormat(workbook.createDataFormat().getFormat("@"));
            for (int index = 0; index < HEADERS.length; index++) {
                header.createCell(index).setCellValue(HEADERS[index]);
                sheet.setColumnWidth(index, 24 * 256);
                sheet.setDefaultColumnStyle(index, textStyle);
            }
            sheet.createFreezePane(0, 1);
            Sheet guide = workbook.createSheet("填写说明");
            List<String> lines = List.of(
                "1. 一行是一个订单 SKU 数量；同一外部订单号可有多行。",
                "2. 条码优先匹配；未填或未匹配时，使用货号+颜色+尺码匹配。",
                "3. FA 中不存在的商品行只记录跳过，不阻断同单其他商品；整单全跳过时不生成空单。",
                "4. 数量必须为正整数；外部订单号必填。",
                "5. 门店和店员均可选；填写店员时可反查门店，两者同时填写必须一致。",
                "6. 下单时间格式支持 yyyy-MM-dd HH:mm:ss、yyyy-MM-dd HH:mm、yyyy-MM-dd。",
                "7. 导入不会增加销量或计费；仓库确认发货时才生成 MALL 销售单并激活溯源码。",
                "8. 单次最多 10000 行，外部订单号最长 80 字符。"
            );
            for (int index = 0; index < lines.size(); index++) {
                guide.createRow(index).createCell(0).setCellValue(lines.get(index));
            }
            guide.setColumnWidth(0, 110 * 256);
            workbook.write(outputStream);
        }
    }

    List<PreparedRow> prepareRows(String tenantId, List<MallOrderExcelRow> sourceRows) {
        List<PreparedRow> prepared = new ArrayList<>();
        for (MallOrderExcelRow source : sourceRows) {
            String orderNo = StringUtils.trimToNull(source.getExternalOrderNo());
            Integer qty = source.getQty();
            String error = null;
            if (orderNo == null) {
                error = "外部订单号不能为空";
            } else if (orderNo.length() > 80) {
                error = "外部订单号不能超过80个字符";
            }
            if (qty == null || qty <= 0) {
                error = joinError(error, "数量必须为正整数");
            }
            LocalDateTime orderTime = null;
            try {
                orderTime = parseOrderTime(source.getOrderTime());
            } catch (DateTimeParseException exception) {
                error = joinError(error, "下单时间格式不正确");
            }

            MallSkuMatcher.Match match = null;
            if (error == null) {
                match = skuMatcher.match(tenantId, source.getBarcode(), source.getProductCode(),
                    source.getColorName(), source.getSizeName());
            }
            prepared.add(new PreparedRow(source.getRowNo(), orderNo, qty == null ? 0 : qty,
                orderTime, null, null, match, error, toRawJson(source), source));
        }
        return resolveOrderAttribution(tenantId, prepared);
    }

    private List<PreparedRow> resolveOrderAttribution(String tenantId, List<PreparedRow> rows) {
        List<PreparedRow> resolved = new ArrayList<>();
        for (List<PreparedRow> group : groupByOrder(rows).values()) {
            if (group.stream().anyMatch(row -> row.error() != null)) {
                continue;
            }
            Set<LocalDateTime> times = new HashSet<>();
            Set<String> storeCodes = new HashSet<>();
            Set<String> staffKeys = new HashSet<>();
            for (PreparedRow row : group) {
                if (row.orderTime() != null) {
                    times.add(row.orderTime());
                }
                if (StringUtils.isNotBlank(row.source().getStoreCode())) {
                    storeCodes.add(row.source().getStoreCode().trim());
                }
                if (StringUtils.isNotBlank(row.source().getSalespersonKey())) {
                    staffKeys.add(row.source().getSalespersonKey().trim());
                }
            }
            String error = null;
            if (times.size() > 1) {
                error = "同一订单的下单时间必须一致";
            } else if (storeCodes.size() > 1 || staffKeys.size() > 1) {
                error = "同一订单的门店和店员必须一致";
            }

            Store store = null;
            Salesperson salesperson = null;
            if (error == null && !staffKeys.isEmpty()) {
                salesperson = resolveSalesperson(tenantId, staffKeys.iterator().next());
                if (salesperson == null) {
                    error = "店员不存在、已停用或姓名重复，请改用店员ID或商城分销员ID";
                } else {
                    store = storeMapper.selectById(salesperson.getStoreId());
                }
            }
            if (error == null && !storeCodes.isEmpty()) {
                String storeCode = storeCodes.iterator().next();
                Store codedStore = storeMapper.selectOne(new LambdaQueryWrapper<Store>()
                    .eq(Store::getTenantId, tenantId)
                    .eq(Store::getCode, storeCode)
                    .last("limit 1"));
                if (codedStore == null || !"0".equals(codedStore.getStatus())) {
                    error = "门店不存在或已停用：" + storeCode;
                } else if (store != null && !Objects.equals(store.getId(), codedStore.getId())) {
                    error = "门店编码与归属店员所属门店不一致";
                } else {
                    store = codedStore;
                }
            }
            if (error == null && store != null
                && (!tenantId.equals(store.getTenantId()) || !"0".equals(store.getStatus()))) {
                error = "归属门店不存在或已停用";
            }

            LocalDateTime orderTime = times.isEmpty() ? null : times.iterator().next();
            for (int index = 0; index < group.size(); index++) {
                PreparedRow row = group.get(index);
                group.set(index, new PreparedRow(row.rowNo(), row.externalOrderNo(), row.qty(),
                    orderTime, store, salesperson, row.match(), joinError(row.error(), error),
                    row.rawContent(), row.source()));
            }
            resolved.addAll(group);
        }
        return resolved;
    }

    private Salesperson resolveSalesperson(String tenantId, String key) {
        Salesperson salesperson = null;
        if (key.matches("\\d+")) {
            try {
                salesperson = salespersonMapper.selectById(Long.parseLong(key));
            } catch (NumberFormatException exception) {
                return null;
            }
        } else {
            salesperson = salespersonMapper.selectOne(new LambdaQueryWrapper<Salesperson>()
                .eq(Salesperson::getTenantId, tenantId)
                .eq(Salesperson::getMallDistributionId, key)
                .last("limit 1"));
            if (salesperson == null) {
                List<Salesperson> nameMatches = salespersonMapper.selectList(
                    new LambdaQueryWrapper<Salesperson>()
                        .eq(Salesperson::getTenantId, tenantId)
                        .eq(Salesperson::getName, key));
                if (nameMatches.size() != 1) {
                    return null;
                }
                salesperson = nameMatches.get(0);
            }
        }
        if (salesperson == null || !tenantId.equals(salesperson.getTenantId())
            || !"0".equals(salesperson.getStatus())) {
            return null;
        }
        return salesperson;
    }

    private MallOrder createNewOrder(String tenantId, String mchId, Long batchId, Long operatorId,
                                     LocalDateTime now, String orderNo, List<PreparedRow> group) {
        PreparedRow first = group.get(0);
        MallOrder order = new MallOrder();
        order.setTenantId(tenantId);
        order.setExternalMchId(mchId);
        order.setExternalOrderNo(orderNo);
        order.setExternalSaleTime(first.orderTime());
        if (first.store() != null) {
            order.setStoreId(first.store().getId());
            order.setMerchantId(first.store().getMerchantId());
        }
        if (first.salesperson() != null) {
            order.setSalespersonId(first.salesperson().getId());
            order.setSalespersonName(StringUtils.left(first.salesperson().getName(), 64));
        }
        order.setStatus(MallOrder.STATUS_PENDING);
        order.setSourceBatchId(batchId);
        order.setContentHash(hash(group));
        order.setVersion(0);
        order.setCreateBy(operatorId);
        order.setCreateTime(now);
        order.setUpdateTime(now);
        orderMapper.insert(order);

        Map<Long, MallOrderItem> items = new LinkedHashMap<>();
        for (PreparedRow row : group) {
            if (row.match() == null || !row.match().found()) {
                continue;
            }
            MallSkuMatcher.Match match = row.match();
            MallOrderItem item = items.get(match.skuId());
            if (item == null) {
                item = new MallOrderItem();
                item.setTenantId(tenantId);
                item.setOrderId(order.getId());
                item.setSourceRowNo(row.rowNo());
                item.setSkuId(match.skuId());
                item.setBarcode(StringUtils.left(StringUtils.defaultString(match.barcode()), 64));
                item.setProductCode(StringUtils.left(StringUtils.defaultString(match.productCode()), 64));
                item.setProductName(StringUtils.left(StringUtils.defaultString(match.productName()), 128));
                item.setColorName(StringUtils.left(StringUtils.defaultString(match.colorName()), 64));
                item.setSizeName(StringUtils.left(StringUtils.defaultString(match.sizeName()), 64));
                item.setUnitPrice(match.retailPrice());
                item.setOrderedQty(0);
                item.setShippedQty(0);
                item.setCreateTime(now);
                item.setUpdateTime(now);
                items.put(match.skuId(), item);
            }
            item.setOrderedQty(item.getOrderedQty() + row.qty());
        }
        for (MallOrderItem item : items.values()) {
            itemMapper.insert(item);
        }
        return order;
    }

    private void addQuantityToOrder(String tenantId, MallOrder order, MallSkuMatcher.Match match,
                                    int qty, LocalDateTime now) {
        MallOrderItem item = itemMapper.selectOne(new LambdaQueryWrapper<MallOrderItem>()
            .eq(MallOrderItem::getOrderId, order.getId())
            .eq(MallOrderItem::getSkuId, match.skuId())
            .last("limit 1"));
        if (item == null) {
            item = new MallOrderItem();
            item.setTenantId(tenantId);
            item.setOrderId(order.getId());
            item.setSkuId(match.skuId());
            item.setBarcode(StringUtils.left(StringUtils.defaultString(match.barcode()), 64));
            item.setProductCode(StringUtils.left(StringUtils.defaultString(match.productCode()), 64));
            item.setProductName(StringUtils.left(StringUtils.defaultString(match.productName()), 128));
            item.setColorName(StringUtils.left(StringUtils.defaultString(match.colorName()), 64));
            item.setSizeName(StringUtils.left(StringUtils.defaultString(match.sizeName()), 64));
            item.setUnitPrice(match.retailPrice());
            item.setOrderedQty(qty);
            item.setShippedQty(0);
            item.setCreateTime(now);
            item.setUpdateTime(now);
            itemMapper.insert(item);
        } else {
            item.setOrderedQty(item.getOrderedQty() + qty);
            item.setUpdateTime(now);
            itemMapper.updateById(item);
        }
        if (MallOrder.STATUS_SHIPPED.equals(order.getStatus())) {
            order.setStatus(MallOrder.STATUS_PARTIAL);
            order.setUpdateTime(now);
            orderMapper.updateById(order);
        }
    }

    private void saveImportRow(String tenantId, Long batchId, PreparedRow prepared,
                               String status, String message, LocalDateTime now) {
        MallImportRow row = new MallImportRow();
        row.setTenantId(tenantId);
        row.setBatchId(batchId);
        row.setRowNo(prepared.rowNo() == null ? 0 : prepared.rowNo());
        row.setExternalOrderNo(StringUtils.left(prepared.externalOrderNo(), 80));
        MallOrderExcelRow source = prepared.source();
        if (source != null) {
            row.setRawProductCode(StringUtils.left(source.getProductCode(), 64));
            row.setRawColorName(StringUtils.left(source.getColorName(), 64));
            row.setRawSizeName(StringUtils.left(source.getSizeName(), 64));
            row.setRawBarcode(StringUtils.left(source.getBarcode(), 64));
            row.setRawQty(source.getQty());
        } else if (prepared.match() != null) {
            row.setRawProductCode(prepared.match().productCode());
            row.setRawColorName(prepared.match().colorName());
            row.setRawSizeName(prepared.match().sizeName());
            row.setRawBarcode(prepared.match().barcode());
            row.setRawQty(prepared.qty());
        }
        row.setRawContent(prepared.rawContent());
        row.setResultStatus(status);
        if (prepared.match() != null) {
            row.setSkuId(prepared.match().skuId());
        }
        row.setMessage(StringUtils.left(message, 1000));
        row.setCreateTime(now);
        importRowMapper.insert(row);
    }

    private void markReprocessed(MallImportRow row, Long operatorId, LocalDateTime now, String message) {
        row.setReprocessedTime(now);
        row.setReprocessedBy(operatorId);
        row.setMessage(StringUtils.left(message, 1000));
    }

    private MallOrder findOrder(String tenantId, String mchId, String orderNo) {
        if (StringUtils.isBlank(orderNo)) {
            return null;
        }
        return orderMapper.selectOne(new LambdaQueryWrapper<MallOrder>()
            .eq(MallOrder::getTenantId, tenantId)
            .eq(MallOrder::getExternalMchId, mchId)
            .eq(MallOrder::getExternalOrderNo, orderNo)
            .last("limit 1"));
    }

    private Map<String, List<PreparedRow>> groupByOrder(List<PreparedRow> rows) {
        Map<String, List<PreparedRow>> groups = new LinkedHashMap<>();
        for (PreparedRow row : rows) {
            String key = StringUtils.defaultString(row.externalOrderNo());
            groups.computeIfAbsent(key, ignored -> new ArrayList<>()).add(row);
        }
        return groups;
    }

    private String hash(List<PreparedRow> rows) {
        StringBuilder builder = new StringBuilder();
        rows.stream().sorted((left, right) -> Integer.compare(
            left.rowNo() == null ? 0 : left.rowNo(), right.rowNo() == null ? 0 : right.rowNo()))
            .forEach(row -> builder.append(row.externalOrderNo()).append('|')
                .append(row.match() == null ? null : row.match().skuId()).append('|')
                .append(row.qty()).append('|')
                .append(row.store() == null ? null : row.store().getId()).append('|')
                .append(row.salesperson() == null ? null : row.salesperson().getId()).append('|')
                .append(row.orderTime()).append('\n'));
        return SecureUtil.sha256(builder.toString());
    }

    private LocalDateTime parseOrderTime(String raw) {
        String value = StringUtils.trimToNull(raw);
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value).atStartOfDay();
        } catch (DateTimeParseException ignored) {
            for (DateTimeFormatter formatter : TIME_FORMATTERS) {
                try {
                    return LocalDateTime.parse(value, formatter);
                } catch (DateTimeParseException exception) {
                    // try next formatter
                }
            }
            throw new DateTimeParseException("无法解析下单时间", value, 0);
        }
    }

    private String resolveMchId(String tenantId) {
        SysTenant tenant = tenantMapper.selectOne(new LambdaQueryWrapper<SysTenant>()
            .eq(SysTenant::getTenantId, tenantId)
            .last("limit 1"));
        if (tenant == null || StringUtils.isBlank(tenant.getMallMchId())) {
            throw new ServiceException("当前企业尚未绑定商城商户号，请联系平台在企业管理中配置");
        }
        return tenant.getMallMchId().trim();
    }

    private SaleImportBatch createBatch(String tenantId, String fileName, LocalDateTime now) {
        SaleImportBatch batch = new SaleImportBatch();
        batch.setTenantId(tenantId);
        batch.setBatchNo(BATCH_PREFIX + now.format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
            + RandomUtil.randomNumbers(4));
        batch.setFileName(StringUtils.left(fileName, 255));
        batch.setStatus(SaleImportBatch.STATUS_PROCESSING);
        batch.setTotalRows(0);
        batch.setOrderCount(0);
        batch.setDuplicateCount(0);
        batch.setErrorCount(0);
        batch.setSkippedRows(0);
        batch.setSkippedQuantity(0);
        batch.setOperatorId(LoginHelper.getUserId());
        batch.setOperatorName(StringUtils.left(LoginHelper.getUsername(), 64));
        batch.setCreateTime(now);
        batch.setUpdateTime(now);
        batchMapper.insert(batch);
        return batch;
    }

    private SaleImportBatch getBatch(String tenantId, Long batchId) {
        SaleImportBatch batch = batchMapper.selectOne(new LambdaQueryWrapper<SaleImportBatch>()
            .eq(SaleImportBatch::getId, batchId)
            .eq(SaleImportBatch::getTenantId, tenantId)
            .likeRight(SaleImportBatch::getBatchNo, BATCH_PREFIX)
            .last("limit 1"));
        if (batch == null) {
            throw new ServiceException("商城履约导入批次不存在", 404);
        }
        return batch;
    }

    private List<MallOrderExcelRow> readRows(InputStream inputStream) {
        List<MallOrderExcelRow> rows = new ArrayList<>();
        FastExcel.read(inputStream, MallOrderExcelRow.class, new AnalysisEventListener<MallOrderExcelRow>() {
            @Override
            public void invoke(MallOrderExcelRow row, AnalysisContext context) {
                if (rows.size() >= MAX_ROWS) {
                    throw new ServiceException("单次最多导入 " + MAX_ROWS + " 行，请拆分文件");
                }
                row.setRowNo(context.readRowHolder().getRowIndex() + 1);
                rows.add(row);
            }

            @Override
            public void doAfterAllAnalysed(AnalysisContext context) {
            }
        }).sheet().doRead();
        return rows;
    }

    private MallOrderExcelRow toExcelRow(MallImportRow row) {
        MallOrderExcelRow source = new MallOrderExcelRow();
        source.setRowNo(row.getRowNo());
        source.setExternalOrderNo(row.getExternalOrderNo());
        source.setBarcode(row.getRawBarcode());
        source.setProductCode(row.getRawProductCode());
        source.setColorName(row.getRawColorName());
        source.setSizeName(row.getRawSizeName());
        source.setQty(row.getRawQty());
        if (StringUtils.isNotBlank(row.getRawContent())) {
            try {
                MallOrderExcelRow parsed = objectMapper.readValue(row.getRawContent(), MallOrderExcelRow.class);
                parsed.setRowNo(row.getRowNo());
                return parsed;
            } catch (JsonProcessingException ignored) {
                return source;
            }
        }
        return source;
    }

    private String toRawJson(MallOrderExcelRow source) {
        try {
            return objectMapper.writeValueAsString(source);
        } catch (JsonProcessingException exception) {
            return null;
        }
    }

    private String joinError(String first, String second) {
        if (first == null) {
            return second;
        }
        if (second == null) {
            return first;
        }
        return first + "；" + second;
    }

    private String friendlyMessage(Exception exception) {
        if (exception instanceof ServiceException serviceException) {
            return serviceException.getMessage();
        }
        return "Excel 解析失败：" + StringUtils.left(exception.getMessage(), 500);
    }

    private MallOrderImportResult result(SaleImportBatch batch) {
        MallOrderImportResult result = new MallOrderImportResult();
        result.setBatchId(batch.getId());
        result.setBatchNo(batch.getBatchNo());
        result.setStatus(batch.getStatus());
        result.setTotalRows(batch.getTotalRows());
        result.setOrderCount(batch.getOrderCount());
        result.setDuplicateCount(batch.getDuplicateCount());
        result.setErrorCount(batch.getErrorCount());
        result.setSkippedRows(batch.getSkippedRows());
        result.setSkippedQuantity(batch.getSkippedQuantity());
        return result;
    }

    private String buildMessage(ImportOutcome outcome, SaleImportBatch batch) {
        StringBuilder message = new StringBuilder();
        message.append("新增履约单 ").append(outcome.newOrderCount()).append(" 张");
        if (outcome.duplicateCount() > 0) {
            message.append("，幂等跳过 ").append(outcome.duplicateCount()).append(" 张");
        }
        message.append("，跳过无匹配商品 ").append(outcome.skippedRows()).append(" 行/")
            .append(outcome.skippedQuantity()).append(" 件");
        if (outcome.errorCount() > 0) {
            message.append("，错误 ").append(outcome.errorCount()).append(" 行");
        }
        return message.toString();
    }

    public record PreparedRow(Integer rowNo, String externalOrderNo, int qty,
                              LocalDateTime orderTime, Store store, Salesperson salesperson,
                              MallSkuMatcher.Match match, String error, String rawContent,
                              MallOrderExcelRow source) {

        public PreparedRow(int rowNo, String externalOrderNo, int qty,
                          LocalDateTime orderTime, Store store, Salesperson salesperson,
                          MallSkuMatcher.Match match, String error, String rawContent) {
            this(rowNo, externalOrderNo, qty, orderTime, store, salesperson, match,
                error, rawContent, null);
        }
    }

    public record ImportOutcome(int newOrderCount, int duplicateCount, int errorCount,
                                int skippedRows, int skippedQuantity) {
    }
}
