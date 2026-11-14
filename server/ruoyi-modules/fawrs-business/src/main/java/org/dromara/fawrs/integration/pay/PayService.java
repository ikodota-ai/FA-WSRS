package org.dromara.fawrs.integration.pay;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 支付（租户按件计费充值，微信 APIv3 Native）
 */
public interface PayService {

    /**
     * 创建充值订单，返回 Native 支付二维码链接（code_url）
     *
     * @param tenantId  租户id
     * @param orderNo   系统支付单号（out_trade_no）
     * @param amount    金额（元）
     * @param body      商品描述
     * @param notifyUrl 回调地址
     */
    String createRechargeOrder(String tenantId, String orderNo, BigDecimal amount, String body, String notifyUrl);

    /**
     * 查询订单支付状态：paid / unpaid / error
     */
    String queryOrderStatus(String orderNo);

    /**
     * 支付回调验签 + 解密（微信 APIv3）
     *
     * @param headers 回调请求头（Wechatpay-Signature 等）
     * @param rawBody 回调原始报文
     * @return 解密后的支付结果
     */
    PayNotifyResult verifyNotify(Map<String, String> headers, String rawBody);

    /**
     * 支付回调解密结果
     *
     * @param outTradeNo    系统支付单号
     * @param transactionId 微信支付单号
     * @param tradeState    交易状态（SUCCESS 等）
     * @param amountTotal   实付金额（分）
     */
    record PayNotifyResult(String outTradeNo, String transactionId, String tradeState, int amountTotal) {
    }
}
