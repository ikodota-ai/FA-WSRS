package org.dromara.fawrs.masterdata.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class ProductImportResult {
    private int total;
    private int success;
    private int failure;
    private int skipped;
    private List<RowError> errors = new ArrayList<>();

    public void addError(int rowNumber, String barcode, String message) {
        errors.add(new RowError(rowNumber, barcode, message));
    }

    @Data
    @AllArgsConstructor
    public static class RowError {
        private int rowNumber;
        private String barcode;
        private String message;
    }
}
