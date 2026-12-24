package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("qrcode_transfer_auth")
public class QrcodeTransferAuth {

    public static final String STATUS_AUTHORIZED = "AUTHORIZED";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long customerId;
    private String externalUseridHash;
    private String mchId;
    private String appid;
    private String sceneId;
    private String outAuthorizationNo;
    private String authorizationId;
    private String channelStatus;
    private LocalDateTime requestTime;
    private LocalDateTime successTime;
    private LocalDateTime expireTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
