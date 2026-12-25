package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("qrcode_claim_owner_log")
public class QrcodeClaimOwnerLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long codeId;
    private String reportOrderNo;
    private Long oldSalespersonId;
    private Long newSalespersonId;
    private String ownerSource;
    private String changeReason;
    private Long operatorId;
    private String operatorName;
    private String traceNo;
    private LocalDateTime createTime;

    @TableField(exist = false)
    private String oldSalespersonName;
    @TableField(exist = false)
    private String newSalespersonName;
}
