package org.dromara.fawrs.billing.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 计费流水（余额快照；幂等键唯一）
 */
@Data
@TableName("billing_flow")
public class BillingFlow {

    /** 业务类型：销售扣费 */
    public static final String BIZ_SALE = "sale";
    /** 业务类型：退货退回 */
    public static final String BIZ_RETURN = "return";
    /** 业务类型：在线充值 */
    public static final String BIZ_RECHARGE_ONLINE = "recharge_online";
    /** 业务类型：手动充值（线下收款） */
    public static final String BIZ_RECHARGE_MANUAL = "recharge_manual";
    /** 业务类型：厂家代充 */
    /** 历史遗留：M4 厂家代充值流水类型（M11-11.0 厂家域已删除，仅用于展示存量流水） */
    public static final String BIZ_RECHARGE_FACTORY = "recharge_factory";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    /** 幂等键（业务侧唯一） */
    private String requestId;
    private String bizType;
    /** 关联单号 */
    private String bizNo;
    /** 变动件数（扣为负/增为正） */
    private Integer changeQty;
    /** 变动后余额快照 */
    private Integer balanceAfter;
    /** 操作人（手动充值审计） */
    private String operator;
    private String remark;
    private LocalDateTime createTime;
}
