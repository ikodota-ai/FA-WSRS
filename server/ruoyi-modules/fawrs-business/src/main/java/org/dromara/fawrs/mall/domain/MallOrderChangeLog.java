package org.dromara.fawrs.mall.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("mall_order_change_log")
public class MallOrderChangeLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long orderId;
    private Long orderItemId;
    private Integer beforeQty;
    private Integer afterQty;
    private String reason;
    private Long operatorId;
    private String operatorName;
    private LocalDateTime createTime;
}
