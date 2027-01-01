package org.dromara.fawrs.platform;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.hutool.core.date.DateUtil;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.billing.domain.BillingFlow;
import org.dromara.fawrs.billing.domain.PayOrder;
import org.dromara.fawrs.billing.domain.TenantBillingConfig;
import org.dromara.fawrs.billing.service.BillingParamService;
import org.dromara.fawrs.scope.PlatformScopeService;
import org.dromara.system.domain.bo.SysTenantBo;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 平台总后台-租户计费（开户/停用恢复/计费参数/手动充值/流水/支付单/运营报表）
 */
@RestController
@RequestMapping("/fawrs/platform")
@RequiredArgsConstructor
public class PlatformTenantController {

    private final PlatformTenantService platformTenantService;
    private final BillingParamService billingParamService;
    private final PlatformScopeService platformScopeService;

    /**
     * 开户（自动建计费账户 + 管理员 + 计费参数继承平台默认值）
     */
    @SaCheckPermission("fawrs:platform:tenantBilling")
    @PostMapping("/tenant/open")
    public R<Map<String, Object>> openTenant(@RequestBody Map<String, Object> body) {
        PlatformGuard.requirePlatform();
        SysTenantBo bo = new SysTenantBo();
        bo.setCompanyName((String) body.get("companyName"));
        bo.setContactUserName((String) body.get("contactUserName"));
        bo.setContactPhone((String) body.get("contactPhone"));
        bo.setTenantId((String) body.get("tenantId"));
        bo.setUsername((String) body.get("username"));
        bo.setPassword((String) body.get("password"));
        bo.setRemark((String) body.get("remark"));
        bo.setLicenseNumber((String) body.get("licenseNumber"));
        bo.setAddress((String) body.get("address"));
        bo.setIntro((String) body.get("intro"));
        bo.setDomain((String) body.get("domain"));
        bo.setMallMchId((String) body.get("mallMchId"));
        bo.setBillingMode((String) body.get("billingMode"));
        if (body.get("trialDays") != null && !body.get("trialDays").toString().isBlank()) {
            bo.setTrialDays(Integer.valueOf(body.get("trialDays").toString()));
        }
        if (body.get("accountCount") != null && !body.get("accountCount").toString().isBlank()) {
            bo.setAccountCount(Long.valueOf(body.get("accountCount").toString()));
        }
        if (body.get("expireTime") != null && !body.get("expireTime").toString().isBlank()) {
            bo.setExpireTime(DateUtil.parse(body.get("expireTime").toString()));
        }
        // 默认企业标准套餐（含企业业务全部菜单）；前端未选择时会提交空字符串。
        Object packageId = body.get("packageId");
        bo.setPackageId(packageId == null || packageId.toString().isBlank()
            ? 900001L : Long.valueOf(packageId.toString()));
        return R.ok(platformTenantService.openTenant(bo));
    }

    /**
     * 停用/恢复租户
     */
    @SaCheckPermission("fawrs:platform:tenantBilling")
    @PutMapping("/tenant/{tenantId}/status/{status}")
    public R<Void> changeStatus(@PathVariable String tenantId, @PathVariable String status) {
        PlatformGuard.requirePlatform();
        platformTenantService.changeTenantStatus(tenantId, status);
        return R.ok();
    }

    /**
     * 租户列表（含余额与计费参数）
     */
    @SaCheckPermission("fawrs:platform:tenantBilling")
    @GetMapping("/tenant/list")
    public R<List<Map<String, Object>>> tenantList() {
        PlatformGuard.requirePlatform();
        return R.ok(platformTenantService.tenantList());
    }

    /**
     * 租户计费参数（平台代管）
     */
    @SaCheckPermission("fawrs:platform:tenantBilling")
    @PutMapping("/tenant/{tenantId}/billing-params")
    public R<Void> saveBillingParams(@PathVariable String tenantId, @RequestBody Map<String, Object> body) {
        PlatformGuard.requirePlatform();
        platformScopeService.checkTenantVisible(platformScopeService.current(), tenantId);
        TenantBillingConfig config = new TenantBillingConfig();
        config.setTenantId(tenantId);
        config.setPricePerItem(body.get("pricePerItem") == null ? null : new BigDecimal(body.get("pricePerItem").toString()));
        config.setOverdraftLimit(body.get("overdraftLimit") == null ? null : Integer.valueOf(body.get("overdraftLimit").toString()));
        config.setBlockOnOverdraft(body.get("blockOnOverdraft") == null ? null : body.get("blockOnOverdraft").toString());
        config.setAlertThreshold(body.get("alertThreshold") == null ? null : Integer.valueOf(body.get("alertThreshold").toString()));
        billingParamService.saveTenantConfig(config);
        return R.ok();
    }

    /**
     * 手动充值（线下收款，写流水 + 操作人审计）
     */
    @SaCheckPermission("fawrs:platform:tenantBilling")
    @PostMapping("/recharge/manual")
    public R<Map<String, Object>> manualRecharge(@RequestBody Map<String, Object> body) {
        PlatformGuard.requirePlatform();
        String tenantId = (String) body.get("tenantId");
        int qty = Integer.parseInt(body.get("qty").toString());
        return R.ok(platformTenantService.manualRecharge(tenantId, qty, (String) body.get("remark")));
    }

    /**
     * 计费流水（跨租户）
     */
    @SaCheckPermission("fawrs:platform:flow")
    @GetMapping("/flow/page")
    public TableDataInfo<BillingFlow> flowPage(@RequestParam(required = false) String tenantId,
                                               @RequestParam(required = false) String bizType,
                                               PageQuery pageQuery) {
        PlatformGuard.requirePlatform();
        return platformTenantService.flowPage(tenantId, bizType, pageQuery);
    }

    /**
     * 支付订单（跨租户）
     */
    @SaCheckPermission("fawrs:platform:payOrder")
    @GetMapping("/pay-order/page")
    public TableDataInfo<PayOrder> payOrderPage(@RequestParam(required = false) String tenantId,
                                                @RequestParam(required = false) String status,
                                                PageQuery pageQuery) {
        PlatformGuard.requirePlatform();
        return platformTenantService.payOrderPage(tenantId, status, pageQuery);
    }

    /**
     * 运营报表
     */
    @SaCheckPermission("fawrs:platform:ops")
    @GetMapping("/ops/stats")
    public R<Map<String, Object>> opsStats() {
        PlatformGuard.requirePlatform();
        return R.ok(platformTenantService.opsStats());
    }
}
