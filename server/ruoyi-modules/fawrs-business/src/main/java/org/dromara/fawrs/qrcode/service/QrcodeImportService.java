package org.dromara.fawrs.qrcode.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeBatch;
import org.dromara.fawrs.qrcode.dto.QrcodeGenerateBody;
import org.dromara.fawrs.qrcode.mapper.QrcodeBatchMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 活码 Excel 导入生成。列【条码/数量/序号长度/批次号名称】；按批次号名称分组各建批次。
 * 厂家条码只用于匹配当前企业 SKU；合法行统一使用全局溯源发号器。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QrcodeImportService {

    private static final int MAX_QUANTITY_PER_ROW = 100000;
    private static final int MAX_SEQ_LEN = 20;

    private final QrcodeActivityService activityService;
    private final QrcodeSkuService skuService;
    private final QrcodeGenerateService generateService;
    private final QrcodeBatchMapper batchMapper;
    private final QrcodeSecretService secretService;

    /**
     * 导入生成（整批一个事务；活动须存在；返回各批次结果）
     */
    @Transactional(rollbackFor = Exception.class)
    public List<QrcodeBatch> importRows(Long activityId, List<QrcodeImportRow> rows, String sourceFile) {
        QrcodeActivity activity = activityService.requireActivity(activityId);
        if (QrcodeActivity.STATUS_FINISHED.equals(activity.getStatus())) {
            throw new ServiceException("活动已结束，不可导入生成");
        }
        if (rows == null || rows.isEmpty()) {
            throw new ServiceException("Excel 无数据行");
        }
        String tenantId = LoginHelper.getTenantId();
        // 提前确保密钥存在（QR sign 依赖；导入即建钥，避免下载时才失败）
        secretService.ensureSecret(tenantId);

        Map<String, List<RowError>> groupErrors = new LinkedHashMap<>();
        Map<String, List<ValidRow>> groupValid = new LinkedHashMap<>();
        Map<String, Integer> groupTotal = new LinkedHashMap<>();
        int rowNo = 1;
        for (QrcodeImportRow row : rows) {
            rowNo++;
            String batchName = row.getBatchName() == null ? "" : row.getBatchName().trim();
            groupTotal.merge(batchName, 1, Integer::sum);
            String error = validateRow(row);
            Long skuId = null;
            if (error == null) {
                try {
                    skuId = skuService.requireByBarcode(row.getBarcode()).skuId();
                } catch (ServiceException exception) {
                    error = exception.getMessage();
                }
            }
            if (error != null) {
                groupErrors.computeIfAbsent(batchName, k -> new ArrayList<>()).add(new RowError(rowNo, error));
            } else {
                groupValid.computeIfAbsent(batchName, k -> new ArrayList<>()).add(new ValidRow(row, skuId));
            }
        }

        long validQuantity = groupValid.values().stream()
            .flatMap(List::stream)
            .mapToLong(validRow -> validRow.row().getQuantity())
            .sum();
        if (validQuantity > 200000L) {
            throw new ServiceException("单次导入生成总数量不能超过 200000");
        }

        List<QrcodeBatch> result = new ArrayList<>();
        for (Map.Entry<String, Integer> group : groupTotal.entrySet()) {
            String batchName = group.getKey();
            List<ValidRow> valid = groupValid.getOrDefault(batchName, List.of());
            List<RowError> errors = groupErrors.getOrDefault(batchName, List.of());

            QrcodeBatch batch;
            if (valid.isEmpty()) {
                batch = new QrcodeBatch();
                batch.setTenantId(tenantId);
                batch.setActivityId(activityId);
                batch.setBatchName(defaultBatchName(batchName));
                batch.setSourceFile(sourceFile);
                batch.setGenerateMode("excel");
                batch.setTotalRows(group.getValue());
                batch.setTotalQuantity(0);
                batch.setSuccessRows(0);
                batch.setFailRows(errors.size());
                batch.setFailDetail(errors.isEmpty() ? null : RowError.toJson(errors));
                batch.setCreateBy(LoginHelper.getUserId());
                batch.setCreateTime(LocalDateTime.now());
                batchMapper.insert(batch);
            } else {
                QrcodeGenerateBody body = new QrcodeGenerateBody();
                body.setActivityId(activityId);
                body.setBatchName(defaultBatchName(batchName));
                body.setItems(valid.stream().map(validRow -> {
                    QrcodeGenerateBody.Item item = new QrcodeGenerateBody.Item();
                    item.setSkuId(validRow.skuId());
                    item.setQuantity(validRow.row().getQuantity());
                    item.setSeqLen(validRow.row().getSeqLen());
                    return item;
                }).toList());
                batch = generateService.generate(tenantId, LoginHelper.getUserId(), body, sourceFile);
                batch.setGenerateMode("excel");
                batch.setTotalRows(group.getValue());
                batch.setFailRows(errors.size());
                batch.setFailDetail(errors.isEmpty() ? null : RowError.toJson(errors));
                batchMapper.updateById(batch);
            }
            result.add(batch);
        }
        log.info("[QRCODE] 导入完成 tenant={} activity={} 批次数={}", tenantId, activityId, result.size());
        return result;
    }

    private String validateRow(QrcodeImportRow row) {
        if (StringUtils.isBlank(row.getBarcode())) {
            return "条码不能为空";
        }
        if (row.getBarcode().trim().length() > 40) {
            return "条码长度不能超过 40";
        }
        if (row.getQuantity() == null || row.getQuantity() < 1 || row.getQuantity() > MAX_QUANTITY_PER_ROW) {
            return "数量须在 1~" + MAX_QUANTITY_PER_ROW + " 之间";
        }
        if (row.getSeqLen() == null || row.getSeqLen() < 1 || row.getSeqLen() > MAX_SEQ_LEN) {
            return "序号长度须在 1~" + MAX_SEQ_LEN + " 之间";
        }
        return null;
    }

    private String defaultBatchName(String batchName) {
        return StringUtils.isBlank(batchName) ? "未命名批次" : batchName;
    }

    /**
     * 序号定长格式化：不足前补 0；超出自然扩位（9999+1 → 10000）
     */
    public static String formatSeq(long seq, int seqLen) {
        String s = String.valueOf(seq);
        if (s.length() >= seqLen) {
            return s;
        }
        return "0".repeat(seqLen - s.length()) + s;
    }

    /**
     * 行错误（行号=Excel 行号含表头偏移）
     */
    private record RowError(int row, String reason) {
        static String toJson(List<RowError> errors) {
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < errors.size(); i++) {
                if (i > 0) {
                    sb.append(',');
                }
                sb.append("{\"row\":").append(errors.get(i).row())
                    .append(",\"reason\":\"").append(errors.get(i).reason()).append("\"}");
            }
            return sb.append(']').toString();
        }
    }

    private record ValidRow(QrcodeImportRow row, Long skuId) {
    }
}
