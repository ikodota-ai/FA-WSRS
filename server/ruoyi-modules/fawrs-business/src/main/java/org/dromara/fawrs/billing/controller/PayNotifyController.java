package org.dromara.fawrs.billing.controller;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.billing.domain.PayOrder;
import org.dromara.fawrs.billing.service.RechargeService;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.integration.pay.PayService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;

/**
 * 支付回调（免登录：微信服务器回调 + 开发期 Mock 回调）
 */
@Slf4j
@RestController
@RequestMapping("/fawrs/pay")
@RequiredArgsConstructor
public class PayNotifyController {

    private final PayService payService;
    private final RechargeService rechargeService;
    private final IntegrationProperties integrationProperties;

    /**
     * 微信支付结果回调（APIv3：验签 + 解密 + 幂等到账）
     * 应答格式：{"code":"SUCCESS"} 否则微信会重试
     */
    @PostMapping("/notify")
    public Map<String, String> notify(HttpServletRequest request, @RequestBody String rawBody) {
        try {
            PayService.PayNotifyResult result = payService.verifyNotify(extractHeaders(request), rawBody);
            if ("SUCCESS".equals(result.tradeState())) {
                rechargeService.creditPaid(result.outTradeNo(), result.transactionId(), result.amountTotal());
            }
            return Map.of("code", "SUCCESS", "message", "成功");
        } catch (Exception e) {
            log.error("[PAY-NOTIFY] 回调处理失败：{}", e.getMessage());
            return Map.of("code", "FAIL", "message", e.getMessage());
        }
    }

    /**
     * 开发期 Mock 回调（仅 provider=mock 可用，模拟微信服务器通知到账）
     */
    @PostMapping("/mock-notify")
    public R<Map<String, Object>> mockNotify(@RequestBody Map<String, Object> body) {
        if (!"mock".equals(integrationProperties.getPay().getProvider())) {
            throw new ServiceException("仅 mock 模式可用", 403);
        }
        if (!integrationProperties.isWechatMockAllowed()) {
            throw new ServiceException("模拟支付回调已禁用，请使用真实微信支付回调", 501);
        }
        String orderNo = (String) body.get("orderNo");
        if (orderNo == null || orderNo.isBlank()) {
            throw new ServiceException("orderNo 不能为空");
        }
        PayOrder order = rechargeService.creditPaid(orderNo, "MOCK-TXN-" + orderNo, 0);
        Map<String, Object> data = new HashMap<>();
        data.put("orderNo", order.getOrderNo());
        data.put("status", order.getStatus());
        return R.ok(data);
    }

    private Map<String, String> extractHeaders(HttpServletRequest request) {
        Map<String, String> headers = new HashMap<>();
        Enumeration<String> names = request.getHeaderNames();
        while (names != null && names.hasMoreElements()) {
            String name = names.nextElement();
            headers.put(name, request.getHeader(name));
        }
        return headers;
    }
}
