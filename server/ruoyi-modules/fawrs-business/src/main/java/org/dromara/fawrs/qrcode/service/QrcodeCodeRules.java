package org.dromara.fawrs.qrcode.service;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;

import java.util.Locale;
import java.util.regex.Pattern;

public final class QrcodeCodeRules {

    private static final int MAX_TRACE_PREFIX_LENGTH = 32;
    private static final int MAX_SEQ_LEN = 20;
    private static final int MAX_ITEM_CODE_LENGTH = 96;
    private static final Pattern TRACE_PREFIX_PATTERN = Pattern.compile("[A-Z0-9_-]+");

    private QrcodeCodeRules() {
    }

    public static String normalizeTracePrefix(String prefix) {
        String normalized = StringUtils.trimToEmpty(prefix).toUpperCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            normalized = "SY";
        }
        if (normalized.length() > MAX_TRACE_PREFIX_LENGTH
            || !TRACE_PREFIX_PATTERN.matcher(normalized).matches()) {
            throw new ServiceException("溯源码前缀仅支持 1~32 位字母、数字、中划线和下划线");
        }
        while (normalized.endsWith("-")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        if (normalized.isEmpty()) {
            throw new ServiceException("溯源码前缀不能只包含中划线");
        }
        return normalized + "-";
    }

    public static String formatSequence(long sequence, int seqLen) {
        if (sequence < 1) {
            throw new ServiceException("序号必须大于 0");
        }
        if (seqLen < 1 || seqLen > MAX_SEQ_LEN) {
            throw new ServiceException("序号长度须在 1~20 之间");
        }
        String value = Long.toString(sequence);
        if (value.length() >= seqLen) {
            return value;
        }
        return "0".repeat(seqLen - value.length()) + value;
    }

    public static String formatItemCode(String barcode, long sequence, int seqLen) {
        String normalizedBarcode = StringUtils.trimToEmpty(barcode);
        if (normalizedBarcode.isEmpty()) {
            throw new ServiceException("商品条码不能为空");
        }
        String itemCode = normalizedBarcode + "-" + formatSequence(sequence, seqLen);
        validateItemCodeLength(itemCode);
        return itemCode;
    }

    public static void validateItemCodeLength(String itemCode) {
        if (itemCode != null && itemCode.length() > MAX_ITEM_CODE_LENGTH) {
            throw new ServiceException("单件码总长度不能超过 96 个字符");
        }
    }
}
