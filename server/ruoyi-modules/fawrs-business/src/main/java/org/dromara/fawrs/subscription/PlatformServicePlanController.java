package org.dromara.fawrs.subscription;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.fawrs.platform.PlatformGuard;
import org.dromara.fawrs.subscription.domain.TenantServicePlan;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/fawrs/platform/service-plans")
@RequiredArgsConstructor
public class PlatformServicePlanController {

    private final ServicePlanService planService;

    @SaCheckPermission("fawrs:platform:servicePlan")
    @GetMapping
    public R<List<TenantServicePlan>> list() {
        PlatformGuard.requirePlatform();
        return R.ok(planService.all());
    }

    @SaCheckPermission("fawrs:platform:servicePlan")
    @PostMapping
    public R<TenantServicePlan> create(@RequestBody TenantServicePlan plan) {
        PlatformGuard.requirePlatform();
        plan.setId(null);
        return R.ok(planService.save(plan));
    }

    @SaCheckPermission("fawrs:platform:servicePlan")
    @PutMapping
    public R<TenantServicePlan> update(@RequestBody TenantServicePlan plan) {
        PlatformGuard.requirePlatform();
        return R.ok(planService.save(plan));
    }

    @SaCheckPermission("fawrs:platform:servicePlan")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        PlatformGuard.requirePlatform();
        planService.delete(id);
        return R.ok();
    }
}
