package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 活码批次（Excel 导入留痕）
 */
@Data
@TableName("qrcode_batch")
public class QrcodeBatch {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    /** 所属活动 */
    private Long activityId;
    /** 批次号名称（Excel 导入列） */
    private String batchName;
    /** 源文件名 */
    private String sourceFile;
    private String generateMode;
    private String traceEnabled;
    private String itemEnabled;
    /** 总行数 */
    private Integer totalRows;
    private Integer totalQuantity;
    /** 成功数 */
    private Integer successRows;
    /** 失败数 */
    private Integer failRows;
    /** 失败明细JSON（行号+原因） */
    private String failDetail;
    /** 操作人 */
    private Long createBy;
    private LocalDateTime createTime;
}
