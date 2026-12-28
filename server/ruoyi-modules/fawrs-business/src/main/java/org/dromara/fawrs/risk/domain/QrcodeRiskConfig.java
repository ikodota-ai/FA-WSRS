package org.dromara.fawrs.risk.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("qrcode_risk_config")
public class QrcodeRiskConfig {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String codeEnabled;
    private Integer codeThreshold;
    private Integer codeWindowDays;
    private String codeActions;
    private String staffEnabled;
    private Integer staffThreshold;
    private Integer staffWindowDays;
    private String staffActions;
    private String storeEnabled;
    private Integer storeThreshold;
    private Integer storeWindowDays;
    private String storeActions;
    private String notifyChannels;
    private Integer smsEscalationMinutes;
    private Integer handleTokenHours;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    public static QrcodeRiskConfig defaults(String tenantId) {
        QrcodeRiskConfig row = new QrcodeRiskConfig();
        row.setTenantId(tenantId);
        row.setCodeEnabled("1");
        row.setCodeThreshold(2);
        row.setCodeWindowDays(0);
        row.setCodeActions("NOTIFY,FREEZE_CODE_CLAIM");
        row.setStaffEnabled("1");
        row.setStaffThreshold(2);
        row.setStaffWindowDays(30);
        row.setStaffActions("NOTIFY,FREEZE_STAFF_COMMISSION");
        row.setStoreEnabled("0");
        row.setStoreThreshold(5);
        row.setStoreWindowDays(30);
        row.setStoreActions("NOTIFY");
        row.setNotifyChannels("IN_APP,WECOM");
        row.setSmsEscalationMinutes(30);
        row.setHandleTokenHours(24);
        return row;
    }
}
