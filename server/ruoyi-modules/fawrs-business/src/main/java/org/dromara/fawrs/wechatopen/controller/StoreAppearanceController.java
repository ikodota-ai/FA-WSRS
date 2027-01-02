package org.dromara.fawrs.wechatopen.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.fawrs.identity.FawrsLoginHelper;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.wechatopen.service.BrandService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/store-api/appearance")
@RequiredArgsConstructor
public class StoreAppearanceController {

    private final BrandService brandService;

    @GetMapping
    public R<Map<String, Object>> current() {
        StoreLoginUser user = FawrsLoginHelper.current();
        return R.ok(brandService.appearanceForClient(user.getTenantId()));
    }

    @PutMapping("/template")
    @SaCheckPermission("fawrs:appearance:edit")
    public R<Void> saveTemplate(@RequestBody Map<String, String> body) {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(StoreIdentities.EMPLOYEE);
        var brand = brandService.get(user.getTenantId());
        brandService.save(user.getTenantId(),
            brand == null ? user.getDisplayName() : brand.getBrandName(),
            brand == null ? null : brand.getLogo(),
            brand == null ? null : brand.getThemeColor(),
            body.get("mobileTemplate"));
        return R.ok();
    }
}
