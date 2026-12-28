package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 溯源码销售周期：同一枚码每次销售上报生成一轮。
 */
@Data
@TableName("qrcode_code_cycle")
public class QrcodeCodeCycle {

    public static final String STATUS_REPORTED = "REPORTED";
    public static final String STATUS_CLAIMED = "CLAIMED";
    public static final String STATUS_RETURNED = "RETURNED";

    public static final String REWARD_NONE = "NONE";
    public static final String REWARD_FAILED = "FAILED";
    public static final String REWARD_SUCCESS = "SUCCESS";

    public static final String BASELINE_NO = "0";
    public static final String BASELINE_YES = "1";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long codeId;
    private Integer cycleNo;
    private Long orderId;
    private Long orderItemId;
    private Long orderQrcodeId;
    private String status;
    private String rewardOutcome;
    private Long reportSalespersonId;
    private Long reportMerchantId;
    private Long reportStoreId;
    private String reportOperatorType;
    private Long reportOperatorId;
    private String reportOperatorName;
    private LocalDateTime reportTime;
    private Long returnId;
    private String returnOrderNo;
    private LocalDateTime returnTime;
    private String baselineFlag;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
