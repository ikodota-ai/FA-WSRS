package org.dromara.fawrs.sales.service;

import org.dromara.fawrs.sales.dto.MallSaleImportRow;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.List;
import java.util.HexFormat;

/**
 * 外部订单内容 hash：忽略 Excel 行号与行顺序。
 */
public final class MallSalePayloadHasher {

    private static final String FIELD_SEPARATOR = "\u001f";
    private static final String ROW_SEPARATOR = "\u001e";

    private MallSalePayloadHasher() {
    }

    public static String hash(List<MallSaleImportRow> rows) {
        List<String> canonicalRows = rows.stream()
            .map(MallSalePayloadHasher::canonicalRow)
            .sorted()
            .toList();
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(String.join(ROW_SEPARATOR, canonicalRows).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 不可用", exception);
        }
    }

    private static String canonicalRow(MallSaleImportRow row) {
        return String.join(FIELD_SEPARATOR,
            normalize(row.getExternalOrderNo()),
            normalize(row.getSalespersonKey()),
            normalize(row.getStoreCode()),
            normalize(row.getSaleTime()),
            normalize(row.getTraceCode()),
            normalize(row.getRemark()));
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim();
    }
}
