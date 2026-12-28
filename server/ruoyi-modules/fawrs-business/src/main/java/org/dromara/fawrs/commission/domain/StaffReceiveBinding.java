package org.dromara.fawrs.commission.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("staff_receive_binding")
public class StaffReceiveBinding {
    public static final String STATUS_BOUND = "BOUND";
    public static final String STATUS_UNBOUND = "UNBOUND";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long salespersonId;
    private String appid;
    private String openidCipher;
    private String openidHash;
    private String status;
    private String bindSource;
    private LocalDateTime bindTime;
    private LocalDateTime unbindTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
