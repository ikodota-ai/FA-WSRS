package org.dromara.fawrs.subscription;

import cn.hutool.core.util.IdUtil;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.billing.domain.PayOrder;
import org.dromara.fawrs.billing.mapper.PayOrderMapper;
import org.dromara.fawrs.billing.service.PayQrCodeRenderer;
import org.dromara.fawrs.integration.pay.PayService;
import org.dromara.fawrs.subscription.domain.TenantServicePlan;
import org.dromara.fawrs.subscription.mapper.TenantServicePlanMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class ServiceRenewalOrderService {

    private final TenantServicePlanMapper planMapper;
    private final PayOrderMapper payOrderMapper;
    private final PayService payService;
    private final TenantRenewalService renewalService;
    private final TenantSubscriptionService subscriptionService;

    @Transactional(rollbackFor = Exception.class)
    public PayOrder createOrder(String tenantId, Long planId) {
        subscriptionService.requireTenant(tenantId);
        TenantServicePlan plan = planMapper.selectById(planId);
        if (plan == null || !"0".equals(plan.getStatus())) {
            throw new ServiceException("服务套餐不存在或已下架");
        }
        int amountFen = plan.getPrice().multiply(BigDecimal.valueOf(100))
            .setScale(0, RoundingMode.HALF_UP).intValueExact();

        PayOrder order = new PayOrder();
        order.setTenantId(tenantId);
        order.setOrderNo("PO" + IdUtil.getSnowflakeNextIdStr());
        order.setOrderType("SERVICE_RENEW");
        order.setServicePlanId(plan.getId());
        order.setServiceMonths(plan.getMonths());
        order.setPackageName(plan.getName());
        order.setBuyQty(0);
        order.setGiftQty(0);
        order.setAmount(amountFen);
        order.setPayerType("tenant");
        order.setStatus("pending");
        order.setCreateTime(LocalDateTime.now());
        payOrderMapper.insert(order);

        String codeUrl = payService.createRechargeOrder(tenantId, order.getOrderNo(), plan.getPrice(),
            "博翔零售-企业服务续费-" + plan.getName(), null);
        order.setCodeUrl(codeUrl);
        order.setQrDataUrl(PayQrCodeRenderer.toPngDataUrl(codeUrl));
        payOrderMapper.updateById(order);
        return order;
    }

    @Transactional(rollbackFor = Exception.class)
    public void creditPaid(PayOrder order) {
        RenewCommand command = new RenewCommand();
        command.setTenantId(order.getTenantId());
        command.setChangeType("WECHAT");
        command.setPlanId(order.getServicePlanId());
        command.setOrderNo(order.getOrderNo());
        command.setMonths(order.getServiceMonths());
        command.setAmountFen(order.getAmount());
        command.setPayChannel("WECHAT");
        command.setOperator("WECHAT");
        command.setRemark("在线支付续费：" + order.getPackageName());
        command.setRestoreStatus(true);
        renewalService.renew(command);
    }
}
