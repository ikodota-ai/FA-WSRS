package org.dromara.fawrs.sales.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class MallSaleImportResult {

    private Long batchId;
    private String batchNo;
    private String status;
    private Integer totalRows = 0;
    private Integer orderCount = 0;
    private Integer duplicateCount = 0;
    private Integer errorCount = 0;
    private String message;
    private List<RowError> errors = new ArrayList<>();

    public record RowError(Integer rowNumber, String externalOrderNo, String traceCode, String message) {
    }
}
