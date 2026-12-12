package org.dromara.fawrs.qrcode.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import cn.hutool.json.JSONUtil;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeBatch;
import org.dromara.fawrs.qrcode.domain.QrcodeBatchItem;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.dto.QrcodeGenerateBody;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeBatchItemMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeBatchMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeItemSequenceMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeTraceSequenceMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class QrcodeGenerateService {

    private static final int MAX_QUANTITY_PER_ITEM = 100000;
    private static final int MAX_SEQ_LEN = 20;
    private static final long MAX_TOTAL_QUANTITY = 200000L;

    private final QrcodeActivityService activityService;
    private final QrcodeActivityMapper activityMapper;
    private final QrcodeSkuService skuService;
    private final QrcodeSecretService secretService;
    private final QrcodeTraceSequenceMapper sequenceMapper;
    private final QrcodeItemSequenceMapper itemSequenceMapper;
    private final QrcodeBatchMapper batchMapper;
    private final QrcodeBatchItemMapper batchItemMapper;
    private final QrcodeUniqueCodeMapper uniqueCodeMapper;
    private final QrcodePrizeService prizeService;

    @Transactional(rollbackFor = Exception.class)
    public QrcodeBatch generate(String tenantId, Long operatorId, QrcodeGenerateBody body, String sourceFile) {
        boolean manual = sourceFile == null;
        QrcodeActivity activity = requireGenerableActivity(body, manual);
        if (sourceFile == null) {
            requireNoExistingBatch(activity);
        }
        List<PreparedItem> preparedItems = prepareItems(body.getItems(), false);
        long totalQuantity = validateTotalQuantity(preparedItems);
        secretService.ensureSecret(tenantId);
        CodeMode mode = resolveCodeMode(body);

        QrcodeBatch batch = insertBatch(tenantId, operatorId, activity, normalizeBatchName(body.getBatchName(), activity),
            sourceFile, preparedItems, totalQuantity, mode);
        writeCodes(activity, batch, preparedItems, totalQuantity, mode);
        return batch;
    }

    @Transactional(rollbackFor = Exception.class)
    public List<QrcodeBatch> generateRows(String tenantId, Long operatorId, QrcodeGenerateBody body) {
        QrcodeActivity activity = requireGenerableActivity(body, true);
        requireNoExistingBatch(activity);
        List<PreparedItem> preparedItems = prepareItems(body.getItems(), true);
        validateTotalQuantity(preparedItems);
        secretService.ensureSecret(tenantId);
        CodeMode mode = resolveCodeMode(body);

        Map<String, List<PreparedItem>> groups = new LinkedHashMap<>();
        for (PreparedItem prepared : preparedItems) {
            String requestedName = StringUtils.isNotBlank(prepared.source().getBatchName())
                ? prepared.source().getBatchName() : body.getBatchName();
            String batchName = normalizeBatchName(requestedName, activity);
            groups.computeIfAbsent(batchName, key -> new ArrayList<>()).add(prepared);
        }

        List<QrcodeBatch> batches = new ArrayList<>();
        for (Map.Entry<String, List<PreparedItem>> entry : groups.entrySet()) {
            List<PreparedItem> groupItems = entry.getValue();
            long groupQuantity = groupItems.stream().mapToLong(item -> item.source().getQuantity()).sum();
            QrcodeBatch batch = insertBatch(tenantId, operatorId, activity, entry.getKey(), null,
                groupItems, groupQuantity, mode);
            writeCodes(activity, batch, groupItems, groupQuantity, mode);
            batches.add(batch);
        }
        return batches;
    }

    private QrcodeActivity requireGenerableActivity(QrcodeGenerateBody body, boolean lockActivity) {
        if (body == null || body.getActivityId() == null) {
            throw new ServiceException("请选择活动");
        }
        if (lockActivity) {
            activityMapper.lockById(body.getActivityId());
        }
        QrcodeActivity activity = activityService.requireActivity(body.getActivityId());
        if (QrcodeActivity.STATUS_FINISHED.equals(activity.getStatus())) {
            throw new ServiceException("活动已结束，不可生成溯源码");
        }
        return activity;
    }

    private void requireNoExistingBatch(QrcodeActivity activity) {
        Long existing = batchMapper.selectCount(new LambdaQueryWrapper<QrcodeBatch>()
            .eq(QrcodeBatch::getActivityId, activity.getId())
        );
        if (existing != null && existing > 0) {
            throw new ServiceException("一个活动只能生成一个批次，请新建活动继续生产");
        }
    }

    private long validateTotalQuantity(List<PreparedItem> preparedItems) {
        long totalQuantity = preparedItems.stream().mapToLong(item -> item.source().getQuantity()).sum();
        if (totalQuantity > MAX_TOTAL_QUANTITY) {
            throw new ServiceException("单次生成总数量不能超过 200000");
        }
        return totalQuantity;
    }

    private QrcodeBatch insertBatch(String tenantId, Long operatorId, QrcodeActivity activity, String batchName,
                                    String sourceFile, List<PreparedItem> preparedItems, long totalQuantity,
                                    CodeMode mode) {
        QrcodeBatch batch = new QrcodeBatch();
        batch.setTenantId(tenantId);
        batch.setActivityId(activity.getId());
        batch.setBatchName(batchName);
        batch.setSourceFile(sourceFile);
        batch.setGenerateMode("sku");
        batch.setTraceEnabled(mode.traceEnabled() ? "1" : "0");
        batch.setItemEnabled(mode.itemEnabled() ? "1" : "0");
        batch.setTotalRows(preparedItems.size());
        batch.setTotalQuantity((int) totalQuantity);
        batch.setSuccessRows(preparedItems.size());
        batch.setFailRows(0);
        batch.setCreateBy(operatorId);
        batch.setCreateTime(LocalDateTime.now());
        batchMapper.insert(batch);
        return batch;
    }

    private List<PreparedItem> prepareItems(List<QrcodeGenerateBody.Item> items, boolean requireBarcode) {
        if (items == null || items.isEmpty()) {
            throw new ServiceException("请至少添加一个商品条码");
        }
        List<PreparedItem> prepared = new ArrayList<>();
        Set<Long> selectedBarcodes = new HashSet<>();
        for (QrcodeGenerateBody.Item item : items) {
            if (item == null) {
                throw new ServiceException("SKU 发码行不能为空");
            }
            if (item.getQuantity() == null || item.getQuantity() < 1
                || item.getQuantity() > MAX_QUANTITY_PER_ITEM) {
                throw new ServiceException("每个 SKU 的生成数量须在 1~" + MAX_QUANTITY_PER_ITEM + " 之间");
            }
            if (item.getSeqLen() == null || item.getSeqLen() < 1 || item.getSeqLen() > MAX_SEQ_LEN) {
                throw new ServiceException("序号长度须在 1~" + MAX_SEQ_LEN + " 之间");
            }
            if (requireBarcode && !selectedBarcodes.add(item.getBarcodeId())) {
                throw new ServiceException("同一商品条码不能重复添加");
            }
            QrcodeSkuService.SkuSnapshot snapshot = requireBarcode
                ? skuService.requireBarcode(item.getBarcodeId(), item.getSkuId())
                : skuService.requireSku(item.getSkuId());
            prepared.add(new PreparedItem(item, snapshot));
        }
        return prepared;
    }

    private CodeMode resolveCodeMode(QrcodeGenerateBody body) {
        boolean traceEnabled = !Boolean.FALSE.equals(body.getTraceEnabled());
        boolean itemEnabled = Boolean.TRUE.equals(body.getItemEnabled());
        if (!traceEnabled && !itemEnabled) {
            throw new ServiceException("请至少选择一种码类型");
        }
        String tracePrefix = null;
        if (traceEnabled) {
            tracePrefix = body.getTracePrefix() == null
                ? "SY" : QrcodeCodeRules.normalizeTracePrefix(body.getTracePrefix());
        }
        return new CodeMode(traceEnabled, itemEnabled, tracePrefix);
    }

    private void writeCodes(QrcodeActivity activity, QrcodeBatch batch, List<PreparedItem> items,
                            long totalQuantity, CodeMode mode) {
        long traceCursor = 0;
        if (mode.traceEnabled()) {
            int updated = sequenceMapper.allocate(totalQuantity);
            Long allocatedEnd = sequenceMapper.lastAllocatedEnd();
            if (updated != 1 || allocatedEnd == null || allocatedEnd < totalQuantity) {
                throw new ServiceException("全局溯源码发号失败，请重试");
            }
            traceCursor = allocatedEnd - totalQuantity + 1;
        }
        LocalDateTime now = LocalDateTime.now();

        for (PreparedItem prepared : items) {
            QrcodeGenerateBody.Item item = prepared.source();
            QrcodeSkuService.SkuSnapshot snapshot = prepared.snapshot();
            Long traceStart = null;
            Long traceEnd = null;
            if (mode.traceEnabled()) {
                traceStart = traceCursor;
                traceEnd = traceCursor + item.getQuantity() - 1;
            }
            Long itemStart = null;
            Long itemEnd = null;
            if (mode.itemEnabled()) {
                int updated = itemSequenceMapper.allocate(batch.getTenantId(), snapshot.barcode(),
                    item.getQuantity());
                Long allocatedEnd = itemSequenceMapper.currentValue(batch.getTenantId(), snapshot.barcode());
                if ((updated != 1 && updated != 2) || allocatedEnd == null) {
                    throw new ServiceException("企业单件码发号失败，请重试");
                }
                itemEnd = allocatedEnd;
                itemStart = itemEnd - item.getQuantity() + 1;
            }

            QrcodeBatchItem batchItem = new QrcodeBatchItem();
            batchItem.setTenantId(batch.getTenantId());
            batchItem.setBatchId(batch.getId());
            batchItem.setActivityId(activity.getId());
            batchItem.setProductId(snapshot.productId());
            batchItem.setSkuId(snapshot.skuId());
            batchItem.setBarcodeSnapshot(snapshot.barcode());
            batchItem.setProductSnapshot(productSnapshotJson(snapshot));
            batchItem.setQuantity(item.getQuantity());
            if (mode.traceEnabled()) {
                batchItem.setSeqLen(item.getSeqLen());
                batchItem.setSeqStart(traceStart);
                batchItem.setSeqEnd(traceEnd);
            }
            if (mode.itemEnabled()) {
                batchItem.setItemSeqLen(item.getSeqLen());
                batchItem.setItemSeqStart(itemStart);
                batchItem.setItemSeqEnd(itemEnd);
            }
            batchItem.setCreateTime(now);
            batchItemMapper.insert(batchItem);

            for (int offset = 0; offset < item.getQuantity(); offset++) {
                QrcodeUniqueCode code = new QrcodeUniqueCode();
                code.setTenantId(batch.getTenantId());
                code.setBarcode(snapshot.barcode());
                if (mode.traceEnabled()) {
                    long sequence = traceStart + offset;
                    String formattedSequence = QrcodeCodeRules.formatSequence(sequence, item.getSeqLen());
                    code.setUniqueValue(mode.tracePrefix() + formattedSequence);
                    code.setSeqNum(sequence);
                    code.setSeqLen(formattedSequence.length());
                }
                if (mode.itemEnabled()) {
                    long sequence = itemStart + offset;
                    String formattedSequence = QrcodeCodeRules.formatSequence(sequence, item.getSeqLen());
                    code.setItemCode(QrcodeCodeRules.formatItemCode(snapshot.barcode(), sequence, item.getSeqLen()));
                    code.setItemSeqNum(sequence);
                    code.setItemSeqLen(formattedSequence.length());
                }
                code.setProductId(snapshot.productId());
                code.setSkuId(snapshot.skuId());
                code.setBatchItemId(batchItem.getId());
                code.setActivityId(activity.getId());
                code.setBatchId(batch.getId());
                code.setStatus(QrcodeUniqueCode.STATUS_UNREPORTED);
                code.setCreateTime(now);
                code.setUpdateTime(now);
                try {
                    uniqueCodeMapper.insert(code);
                } catch (DuplicateKeyException exception) {
                    throw new ServiceException("码值唯一约束冲突，请重试");
                }
            }
            if (mode.traceEnabled()) {
                traceCursor = traceEnd + 1;
            }
        }
        prizeService.recalculateAutoFallback(activity);
    }

    private String productSnapshotJson(QrcodeSkuService.SkuSnapshot snapshot) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("brand", snapshot.brand());
        values.put("productCode", snapshot.productCode());
        values.put("productName", snapshot.productName());
        values.put("colorName", snapshot.colorName());
        values.put("sizeName", snapshot.sizeName());
        values.put("barcode", snapshot.barcode());
        values.put("retailPrice", snapshot.retailPrice());
        return JSONUtil.toJsonStr(values);
    }

    private String normalizeBatchName(String batchName, QrcodeActivity activity) {
        String normalized = StringUtils.trimToEmpty(batchName);
        if (normalized.isEmpty()) {
            normalized = StringUtils.trimToEmpty(activity.getName());
        }
        if (normalized.isEmpty()) {
            normalized = "未命名批次";
        }
        if (normalized.length() > 100) {
            throw new ServiceException("批次名称不能超过 100 个字符");
        }
        return normalized;
    }

    private record PreparedItem(QrcodeGenerateBody.Item source, QrcodeSkuService.SkuSnapshot snapshot) {
    }

    private record CodeMode(boolean traceEnabled, boolean itemEnabled, String tracePrefix) {
    }
}
