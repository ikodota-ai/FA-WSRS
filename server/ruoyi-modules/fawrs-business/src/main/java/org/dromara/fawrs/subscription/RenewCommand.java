package org.dromara.fawrs.subscription;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class RenewCommand {

    private String tenantId;
    private String changeType;
    /** 可选：同时变更计费方式 ITEM/PERIOD/NONE；为空表示不变。 */
    private String billingMode;
    /** false 时只变更计费方式/登记收款，不修改服务到期时间。默认 true，兼容原续费请求。 */
    private Boolean adjustExpiry;
    private Long planId;
    private String orderNo;
    private Integer months;
    private LocalDateTime newExpireTime;
    private Integer amountFen;
    private String payChannel;
    private String operator;
    private String remark;
    private Boolean restoreStatus;
    /** 人工停用必须由平台显式确认恢复；在线支付不会设置此标记。 */
    private Boolean restoreManual;
}
