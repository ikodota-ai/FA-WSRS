package org.dromara.fawrs.subscription;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.billing.domain.PayOrder;
import org.dromara.fawrs.billing.service.RechargeService;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.subscription.domain.TenantRenewalRecord;
import org.dromara.fawrs.subscription.domain.TenantServicePlan;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

@RestController
@RequestMapping("/fawrs/subscription")
@RequiredArgsConstructor
public class EnterpriseSubscriptionController {

    private final TenantSubscriptionService subscriptionService;
    private final TenantRenewalService renewalService;
    private final ServicePlanService planService;
    private final ServiceRenewalOrderService renewalOrderService;
    private final RechargeService rechargeService;
    private final IntegrationProperties integrationProperties;
    private final RenewalModeGuard renewalModeGuard;

    @GetMapping("/current")
    public R<TenantSubscriptionService.SubscriptionView> current() {
        return R.ok(subscriptionService.get(LoginHelper.getTenantId()));
    }

    @GetMapping("/plans")
    public R<List<TenantServicePlan>> plans() {
        return R.ok(planService.onShelf());
    }

    @GetMapping("/pay-config")
    public R<Map<String, Object>> payConfig() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("provider", integrationProperties.getPay().getProvider());
        data.put("mockPayEnabled", "mock".equals(integrationProperties.getPay().getProvider())
            && integrationProperties.isWechatMockAllowed());
        data.put("graceDays", renewalModeGuard.graceDays());
        return R.ok(data);
    }

    @GetMapping("/records")
    public R<List<TenantRenewalRecord>> records(@RequestParam(defaultValue = "20") int limit) {
        return R.ok(renewalService.recentRecords(LoginHelper.getTenantId(), limit));
    }

    @PostMapping("/orders")
    public R<PayOrder> createOrder(@RequestBody Map<String, Long> body) {
        Long planId = body == null ? null : body.get("planId");
        return R.ok(renewalOrderService.createOrder(LoginHelper.getTenantId(), planId));
    }

    @GetMapping("/orders/{orderNo}")
    public R<PayOrder> order(@PathVariable String orderNo) {
        return R.ok(rechargeService.queryOrder(LoginHelper.getTenantId(), orderNo));
    }
}
