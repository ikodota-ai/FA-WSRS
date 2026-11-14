package org.dromara.fawrs.qrcode.gateway;

/**
 * 红包发放通道（PRD §18.7：优先企业微信企业红包[external_userid 直达零钱]，备选商家转账到零钱）
 * Mock 先行契约先行：Mock 实现即返单号；真实实现待租户级凭证演练接入（11.7，《WECHAT-COM-MAPPING.md》契约）
 */
public interface RedpackGateway {

    /** 通道标识（claim_log.channel：wework_redpack/wx_transfer/mock） */
    String channel();

    /**
     * 发放红包到企微外部联系人
     *
     * @param tenantId     租户id（取租户级凭证）
     * @param externalUid  企微 external_userid（原文，非脱敏）
     * @param amountFen    金额（分）
     * @param activityName 活动名（红包场景文案）
     * @return 通道单号
     */
    String sendRedpack(String tenantId, String externalUid, int amountFen, String activityName);
}
