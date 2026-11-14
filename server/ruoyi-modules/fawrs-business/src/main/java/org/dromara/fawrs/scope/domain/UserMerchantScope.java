package org.dromara.fawrs.scope.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 子账号-商家数据范围授权
 */
@Data
@TableName("user_merchant_scope")
public class UserMerchantScope {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long userId;
    private Long merchantId;
    private Long createBy;
    private LocalDateTime createTime;
}
