package org.dromara.fawrs.integration.pay;

import org.dromara.common.core.exception.ServiceException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 支付关闭（provider=disabled）
 */
@Service
@ConditionalOnProperty(name = "fawrs.integration.pay.provider", havingValue = "disabled")
public class DisabledPayService implements PayService {

    @Override
    public String createRechargeOrder(String tenantId, String orderNo, BigDecimal amount, String body, String notifyUrl) {
        throw new ServiceException("在线支付未启用，请联系平台线下充值", 501);
    }

    @Override
    public String queryOrderStatus(String orderNo) {
        return "error";
    }

    @Override
    public PayNotifyResult verifyNotify(Map<String, String> headers, String rawBody) {
        throw new ServiceException("在线支付未启用", 501);
    }
}
