package org.dromara.fawrs.integration.pay;

import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 支付 Mock：本地模拟下单与支付成功（M3 充值联调用）
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "fawrs.integration.pay.provider", havingValue = "mock", matchIfMissing = true)
public class MockPayService implements PayService {

    @Override
    public String createRechargeOrder(String tenantId, String orderNo, BigDecimal amount, String body, String notifyUrl) {
        log.info("[MOCK-PAY] 模拟创建充值订单 tenant={} orderNo={} amount={}", tenantId, orderNo, amount);
        return "mock://pay/native?orderNo=" + orderNo + "&amount=" + amount;
    }

    @Override
    public String queryOrderStatus(String orderNo) {
        log.info("[MOCK-PAY] 模拟查询订单 {} -> unpaid（以回调为准）", orderNo);
        return "unpaid";
    }

    @Override
    public PayNotifyResult verifyNotify(Map<String, String> headers, String rawBody) {
        // Mock 通道不验签：直接按 JSON 解析（仅开发联调）
        try {
            var node = JSONUtil.parseObj(rawBody);
            return new PayNotifyResult(
                node.getStr("outTradeNo"),
                node.getStr("transactionId", "MOCK-TXN-" + System.currentTimeMillis()),
                node.getStr("tradeState", "SUCCESS"),
                node.getInt("amountTotal", 0));
        } catch (Exception e) {
            throw new ServiceException("Mock 回调报文解析失败：" + e.getMessage());
        }
    }
}
