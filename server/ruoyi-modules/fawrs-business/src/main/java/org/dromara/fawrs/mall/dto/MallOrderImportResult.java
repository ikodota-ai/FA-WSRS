package org.dromara.fawrs.mall.dto;

import lombok.Data;

@Data
public class MallOrderImportResult {

    private Long batchId;
    private String batchNo;
    private String status;
    private Integer totalRows = 0;
    private Integer orderCount = 0;
    private Integer duplicateCount = 0;
    private Integer errorCount = 0;
    private Integer skippedRows = 0;
    private Integer skippedQuantity = 0;
    private String message;
}
