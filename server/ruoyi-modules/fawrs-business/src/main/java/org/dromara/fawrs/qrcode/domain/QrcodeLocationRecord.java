package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 顾客领奖定位与授权失败记录。坐标降精度保存，不代表持续轨迹。
 */
@Data
@TableName("qrcode_location_record")
public class QrcodeLocationRecord {

    public static final String STATUS_AUTHORIZED = "AUTHORIZED";
    public static final String STATUS_DENIED = "DENIED";
    public static final String STATUS_TIMEOUT = "TIMEOUT";
    public static final String STATUS_UNSUPPORTED = "UNSUPPORTED";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long codeId;
    private Long cycleId;
    private Long activityId;
    private Long bindId;
    private Long customerId;
    private Long scanLogId;
    private String purpose;
    private String status;
    private BigDecimal latitude;
    private BigDecimal longitude;
    private Integer accuracyM;
    private LocalDateTime locationTime;
    private String ip;
    private String userAgent;
    private String failReason;
    private LocalDateTime createTime;
}
