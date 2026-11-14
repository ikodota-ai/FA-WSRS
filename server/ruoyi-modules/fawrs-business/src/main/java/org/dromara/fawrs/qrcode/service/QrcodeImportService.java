package org.dromara.fawrs.qrcode.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeBatch;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeBatchMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 活码 Excel 导入生成（PRD 18.5）
 * 列【条码/数量/序号长度/批次号名称】；按批次号名称分组各建批次；
 * 序号 = 该条码当前已生成最大序号 +1 起连续（同事务内内存续排）；超位自动扩位；
 * 行级校验失败记入批次失败明细（不阻断合法行）；唯一值 uk 兜底并发导入冲突
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QrcodeImportService {

    private static final int MAX_QUANTITY_PER_ROW = 100000;
    private static final int MAX_SEQ_LEN = 20;

    private final QrcodeActivityService activityService;
    private final QrcodeBatchMapper batchMapper;
    private final QrcodeUniqueCodeMapper uniqueCodeMapper;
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
        Map<String, List<QrcodeImportRow>> groupValid = new LinkedHashMap<>();
        Map<String, Integer> groupTotal = new LinkedHashMap<>();
        int rowNo = 1;
        for (QrcodeImportRow row : rows) {
            rowNo++;
            String batchName = row.getBatchName() == null ? "" : row.getBatchName().trim();
            groupTotal.merge(batchName, 1, Integer::sum);
            String error = validateRow(row);
            if (error != null) {
                groupErrors.computeIfAbsent(batchName, k -> new ArrayList<>()).add(new RowError(rowNo, error));
            } else {
                groupValid.computeIfAbsent(batchName, k -> new ArrayList<>()).add(row);
            }
        }

        Map<String, Long> seqCursor = new HashMap<>();
        List<QrcodeBatch> result = new ArrayList<>();
        for (Map.Entry<String, Integer> group : groupTotal.entrySet()) {
            String batchName = group.getKey();
            List<QrcodeImportRow> valid = groupValid.getOrDefault(batchName, List.of());
            List<RowError> errors = groupErrors.getOrDefault(batchName, List.of());

            QrcodeBatch batch = new QrcodeBatch();
            batch.setTenantId(tenantId);
            batch.setActivityId(activityId);
            batch.setBatchName(StringUtils.isBlank(batchName) ? "未命名批次" : batchName);
            batch.setSourceFile(sourceFile);
            batch.setTotalRows(group.getValue());
            batch.setSuccessRows(valid.size());
            batch.setFailRows(errors.size());
            batch.setFailDetail(errors.isEmpty() ? null : RowError.toJson(errors));
            batch.setCreateBy(LoginHelper.getUserId());
            batch.setCreateTime(LocalDateTime.now());
            batchMapper.insert(batch);

            for (QrcodeImportRow row : valid) {
                generateRowCodes(tenantId, activityId, batch.getId(), row, seqCursor);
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

    /**
     * 逐行生成 quantity 个唯一码（序号从 max+1 内存续排；条码间互不影响）
     */
    private void generateRowCodes(String tenantId, Long activityId, Long batchId,
                                  QrcodeImportRow row, Map<String, Long> seqCursor) {
        String barcode = row.getBarcode().trim();
        long next = seqCursor.computeIfAbsent(barcode, key -> {
            Object max = uniqueCodeMapper.selectObjs(new QueryWrapper<QrcodeUniqueCode>()
                    .select("ifnull(max(seq_num), 0) as m")
                    .eq("barcode", key))
                .stream().findFirst().orElse(0L);
            return ((Number) max).longValue() + 1;
        });
        LocalDateTime now = LocalDateTime.now();
        for (int i = 0; i < row.getQuantity(); i++) {
            long seq = next++;
            QrcodeUniqueCode code = new QrcodeUniqueCode();
            code.setTenantId(tenantId);
            code.setBarcode(barcode);
            code.setSeqNum(seq);
            String formatted = formatSeq(seq, row.getSeqLen());
            code.setSeqLen(formatted.length());
            code.setUniqueValue(barcode + formatted);
            code.setActivityId(activityId);
            code.setBatchId(batchId);
            code.setStatus(QrcodeUniqueCode.STATUS_UNREPORTED);
            code.setCreateTime(now);
            try {
                uniqueCodeMapper.insert(code);
            } catch (DuplicateKeyException e) {
                throw new ServiceException("唯一值冲突（存在并发导入或重复码值：" + code.getUniqueValue() + "），请重试");
            }
        }
        seqCursor.put(barcode, next);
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
}
