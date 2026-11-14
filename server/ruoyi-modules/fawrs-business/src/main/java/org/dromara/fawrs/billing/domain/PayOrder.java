package org.dromara.fawrs.billing.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 支付订单（Native 扫码充值；微信单号唯一做到账幂等）
 */
@Data
@TableName("pay_order")
public class PayOrder {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String orderNo;
    /** 档位id（快照） */
    private Long packageId;
    private String packageName;
    private Integer buyQty;
    private Integer giftQty;
    /** 金额（分） */
    private Integer amount;
    /** 付款方（tenant租户自付/factory厂家代付） */
    private String payerType;
    /** 代付厂家id（payer_type=factory 时非空） */
    /** 状态（pending待支付/paid已支付/closed已关闭） */
    private String status;
    /** 微信支付单号（到账幂等） */
    private String transactionId;
    /** Native 二维码链接 */
    private String codeUrl;
    private LocalDateTime paidTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
