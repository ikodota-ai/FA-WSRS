package org.dromara.fawrs.commission.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("staff_commission_config")
public class StaffCommissionConfig {
    public static final String CHANNEL_WX_TRANSFER = "WX_TRANSFER";
    public static final String CHANNEL_OFFLINE_WECHAT = "OFFLINE_WECHAT";
    public static final String CHANNEL_OFFLINE_ALIPAY = "OFFLINE_ALIPAY";
    public static final String CHANNEL_OFFLINE_BANK = "OFFLINE_BANK";
    public static final String CHANNEL_OFFLINE_CASH = "OFFLINE_CASH";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String enabled;
    private BigDecimal rate;
    private Integer settleDays;
    private String channels;
    private String wxSceneId;
    private String wxSceneReport;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    public static StaffCommissionConfig defaults(String tenantId) {
        StaffCommissionConfig config = new StaffCommissionConfig();
        config.setTenantId(tenantId);
        config.setEnabled("0");
        config.setRate(new BigDecimal("5.00"));
        config.setSettleDays(7);
        config.setChannels(CHANNEL_OFFLINE_WECHAT);
        return config;
    }
}
