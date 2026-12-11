package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("qrcode_batch_item")
public class QrcodeBatchItem {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long batchId;
    private Long activityId;
    private Long productId;
    private Long skuId;
    private String barcodeSnapshot;
    private String productSnapshot;
    private Integer quantity;
    private Integer seqLen;
    private Long seqStart;
    private Long seqEnd;
    private Long itemSeqStart;
    private Long itemSeqEnd;
    private Integer itemSeqLen;
    private LocalDateTime createTime;
}
