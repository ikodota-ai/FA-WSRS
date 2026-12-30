package org.dromara.fawrs.identity.controller;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.fawrs.identity.FawrsLoginHelper;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.identity.dto.StoreLoginBody;
import org.dromara.fawrs.identity.service.StoreAuthService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.dromara.fawrs.wechatopen.service.BrandService;

import java.util.HashMap;
import java.util.Map;

/**
 * 门店端认证（登录/登出/当前身份）
 */
@Validated
@RestController
@RequestMapping("/store-api/auth")
@RequiredArgsConstructor
public class StoreAuthController {

    private final StoreAuthService storeAuthService;
    private final BrandService brandService;

    /**
     * 品牌配置下发（免登录；登录页与"我的"页共用）。代发小程序带 tenantId 时下发租户品牌，否则平台默认品牌
     */
    @GetMapping("/brand")
    public R<Map<String, Object>> brand(@RequestParam(required = false) String tenantId) {
        return R.ok(brandService.brandForClient(tenantId));
    }

    @PostMapping("/login")
    public R<Map<String, Object>> login(@Validated @RequestBody StoreLoginBody body) {
        StoreLoginUser user = storeAuthService.login(body.getIdentity(), body.getCode(), body.getStaffName(), body.getPassword());
        String token = FawrsLoginHelper.login(user);
        Map<String, Object> data = new HashMap<>();
        data.put("access_token", token);
        data.put("clientId", FawrsLoginHelper.STORE_CLIENT_ID);
        data.put("identity", user.getIdentity());
        data.put("displayName", user.getDisplayName());
        data.put("merchantId", user.getMerchantId());
        data.put("storeId", user.getStoreId());
        data.put("salespersonId", user.getSalespersonId());
        data.put("storeCode", user.getStoreCode());
        data.put("storeName", user.getStoreName());
        data.put("tenantId", user.getTenantId());
        data.put("username", user.getUsername());
        data.put("permissions", user.getMenuPermission());
        return R.ok(data);
    }

    @PostMapping("/logout")
    public R<Void> logout() {
        FawrsLoginHelper.logout();
        return R.ok();
    }

    @GetMapping("/info")
    public R<StoreLoginUser> info() {
        return R.ok(FawrsLoginHelper.current());
    }
}
