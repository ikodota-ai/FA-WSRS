package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 溯源码人工操作审计。
 */
@Data
@TableName("qrcode_code_operation_log")
public class QrcodeCodeOperationLog {

    public static final String ACTION_MANUAL_REACTIVATE = "MANUAL_REACTIVATE";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long codeId;
    private Long cycleId;
    private String action;
    private String reason;
    private Long operatorId;
    private String operatorName;
    private LocalDateTime createTime;
}
