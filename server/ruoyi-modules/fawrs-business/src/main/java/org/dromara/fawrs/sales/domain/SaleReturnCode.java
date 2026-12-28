package org.dromara.fawrs.sales.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 退货单中的具体溯源码及被退回的销售周期。
 */
@Data
@TableName("sale_return_code")
public class SaleReturnCode {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long returnId;
    private Long returnItemId;
    private Long orderId;
    private Long orderItemId;
    private Long codeId;
    private Long cycleId;
    private String uniqueValue;
    private LocalDateTime createTime;
}
