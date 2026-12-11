package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("qrcode_item_sequence")
public class QrcodeItemSequence {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String barcode;
    private Long currentValue;
    private LocalDateTime updateTime;
}
