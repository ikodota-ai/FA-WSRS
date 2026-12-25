package org.dromara.fawrs.billing.controller;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.billing.domain.BillingFlow;
import org.dromara.fawrs.billing.domain.PayOrder;
import org.dromara.fawrs.billing.domain.RechargePackage;
import org.dromara.fawrs.billing.service.BillingParamService;
import org.dromara.fawrs.billing.service.BillingService;
import org.dromara.fawrs.billing.service.PayQrCodeRenderer;
import org.dromara.fawrs.billing.service.RechargeService;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import cn.dev33.satoken.annotation.SaCheckPermission;

/**
 * 批发商计费充值（批发商后台 + 续费 H5 共用）
 */
@RestController
@RequestMapping("/fawrs/billing")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:billing:list")
public class BillingController {

    private final BillingService billingService;
    private final BillingParamService billingParamService;
    private final RechargeService rechargeService;
    private final IntegrationProperties integrationProperties;

    /**
     * 计费总览：余额 + 生效参数
     */
    @GetMapping("/overview")
    public R<Map<String, Object>> overview() {
        String tenantId = LoginHelper.getTenantId();
        BillingParamService.EffectiveParams params = billingParamService.resolve(tenantId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("balance", billingService.balance(tenantId));
        data.put("pricePerItem", params.pricePerItem());
        data.put("alertThreshold", params.alertThreshold());
        data.put("thresholdMin", params.thresholdMin());
        data.put("thresholdMax", params.thresholdMax());
        data.put("overdraftLimit", params.overdraftLimit());
        data.put("blockOnOverdraft", params.blockOnOverdraft());
        data.put("payProvider", integrationProperties.getPay().getProvider());
        data.put("mockPayEnabled", "mock".equals(integrationProperties.getPay().getProvider())
            && integrationProperties.isWechatMockAllowed());
        return R.ok(data);
    }

    /**
     * 计费流水分页
     */
    @GetMapping("/flows")
    public TableDataInfo<BillingFlow> flows(@RequestParam(required = false) String bizType, PageQuery pageQuery) {
        return rechargeService.pageFlows(LoginHelper.getTenantId(), bizType, pageQuery);
    }

    /**
     * 上架充值档位
     */
    @GetMapping("/packages")
    public R<List<RechargePackage>> packages() {
        return R.ok(rechargeService.onShelfPackages());
    }

    /**
     * 创建充值支付单
     */
    @PostMapping("/recharge/{packageId}")
    public R<Map<String, Object>> recharge(@PathVariable Long packageId) {
        String tenantId = LoginHelper.getTenantId();
        PayOrder order = rechargeService.createPayOrder(tenantId, packageId, "tenant");
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("orderNo", order.getOrderNo());
        data.put("codeUrl", order.getCodeUrl());
        data.put("qrDataUrl", PayQrCodeRenderer.toPngDataUrl(order.getCodeUrl()));
        data.put("amount", order.getAmount());
        data.put("packageName", order.getPackageName());
        data.put("buyQty", order.getBuyQty());
        data.put("giftQty", order.getGiftQty());
        return R.ok(data);
    }

    /**
     * 支付单状态轮询
     */
    @GetMapping("/pay-order/{orderNo}")
    public R<PayOrder> payOrder(@PathVariable String orderNo) {
        return R.ok(rechargeService.queryOrder(LoginHelper.getTenantId(), orderNo));
    }

    /**
     * 充值记录分页
     */
    @GetMapping("/pay-orders")
    public TableDataInfo<PayOrder> payOrders(PageQuery pageQuery) {
        return rechargeService.pageForTenant(LoginHelper.getTenantId(), pageQuery);
    }

    /**
     * 提醒阈值自调（平台范围内）
     */
    @PutMapping("/threshold")
    public R<Void> threshold(@RequestBody Map<String, Integer> body) {
        Integer threshold = body.get("threshold");
        if (threshold == null) {
            throw new org.dromara.common.core.exception.ServiceException("threshold 不能为空");
        }
        billingParamService.updateThreshold(LoginHelper.getTenantId(), threshold);
        return R.ok();
    }
}
