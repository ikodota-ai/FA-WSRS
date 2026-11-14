package org.dromara.fawrs.erp.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * ERP 同步日志（推送留痕/手动重推/定时补偿；失败不阻塞门店业务）
 */
@Data
@TableName("erp_sync_log")
public class ErpSyncLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    /** 单据类型（sale销售单/return退货单） */
    private String docType;
    private Long docId;
    private String docNo;
    /** 状态（pending待推送/success成功/error失败） */
    private String status;
    private Integer retryCount;
    /** ERP 回写单号 */
    private String erpDocNo;
    private String requestPayload;
    private String responsePayload;
    private String errorMsg;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
