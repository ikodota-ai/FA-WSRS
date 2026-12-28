package org.dromara.fawrs.commission.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("staff_commission_deduction")
public class StaffCommissionDeduction {
    public static final String TYPE_AUTO = "AUTO";
    public static final String TYPE_OFFLINE = "OFFLINE";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long recoveryId;
    private Long commissionId;
    private Long salespersonId;
    private String type;
    private Integer amountFen;
    private String requestNo;
    private String transactionNo;
    private String voucherUrl;
    private String remark;
    private Long operatorId;
    private String operatorName;
    private LocalDateTime createTime;
}
