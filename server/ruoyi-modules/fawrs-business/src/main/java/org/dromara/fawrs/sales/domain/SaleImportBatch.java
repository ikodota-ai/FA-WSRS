package org.dromara.fawrs.sales.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sale_import_batch")
public class SaleImportBatch {

    public static final String STATUS_PROCESSING = "PROCESSING";
    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_FAILED = "FAILED";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String batchNo;
    private String fileName;
    private String status;
    private Integer totalRows;
    private Integer orderCount;
    private Integer duplicateCount;
    private Integer errorCount;
    private Integer skippedRows;
    private Integer skippedQuantity;
    private String errorMessage;
    private Long operatorId;
    private String operatorName;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
