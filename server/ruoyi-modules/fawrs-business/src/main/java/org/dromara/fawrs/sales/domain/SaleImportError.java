package org.dromara.fawrs.sales.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sale_import_error")
public class SaleImportError {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long batchId;
    private Integer rowNo;
    private String externalOrderNo;
    private String uniqueValue;
    private String errorMessage;
    private LocalDateTime createTime;
}
