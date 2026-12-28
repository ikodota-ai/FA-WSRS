package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("qrcode_add_intent")
public class QrcodeAddIntent {

    public static final String STATUS_CREATED = "CREATED";
    public static final String STATUS_ADDED = "ADDED";
    public static final String STATUS_EXPIRED = "EXPIRED";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long codeId;
    private Long cycleId;
    private Long claimSalespersonId;
    private String uniqueValue;
    private String stateHash;
    private String status;
    private String configId;
    private String qrUrl;
    private String externalUserid;
    private LocalDateTime expireTime;
    private LocalDateTime addedTime;
    private LocalDateTime createTime;
}
