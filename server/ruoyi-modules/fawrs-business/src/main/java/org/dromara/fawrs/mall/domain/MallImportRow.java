package org.dromara.fawrs.mall.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("mall_import_row")
public class MallImportRow {

    public static final String RESULT_IMPORTED = "IMPORTED";
    public static final String RESULT_SKIPPED_NO_SKU = "SKIPPED_NO_SKU";
    public static final String RESULT_ERROR = "ERROR";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long batchId;
    private Integer rowNo;
    private String externalOrderNo;
    private String rawProductCode;
    private String rawColorName;
    private String rawSizeName;
    private String rawBarcode;
    private Integer rawQty;
    private String rawContent;
    private String resultStatus;
    private Long skuId;
    private String message;
    private LocalDateTime reprocessedTime;
    private Long reprocessedBy;
    private LocalDateTime createTime;
}
