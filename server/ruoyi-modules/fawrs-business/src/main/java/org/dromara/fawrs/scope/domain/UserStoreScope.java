package org.dromara.fawrs.scope.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 子账号-门店数据范围授权
 */
@Data
@TableName("user_store_scope")
public class UserStoreScope {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long userId;
    private Long storeId;
    private Long createBy;
    private LocalDateTime createTime;
}
