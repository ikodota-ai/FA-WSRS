package org.dromara.fawrs.org.controller;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.identity.FawrsLoginHelper;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.org.service.SalespersonService;
import org.dromara.common.core.exception.ServiceException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 门店端-营业员管理（门店账号全权管理；店员仅可查在岗列表用于报单归属）
 */
@RestController
@RequestMapping("/store-api/org/salesperson")
@RequiredArgsConstructor
public class StoreOrgController {

    private final SalespersonService salespersonService;
    private final StoreMapper storeMapper;

    /**
     * 本店店员列表：store 看全部（管理）；staff 仅看在岗（报单归属选择）
     */
    @GetMapping("/list")
    public R<List<Salesperson>> list(@RequestParam(required = false) Long storeId) {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(
            StoreIdentities.MERCHANT, StoreIdentities.STORE, StoreIdentities.STAFF);
        Long effectiveStoreId = user.getStoreId();
        if (StoreIdentities.MERCHANT.equals(user.getIdentity())) {
            if (storeId == null) {
                throw new ServiceException("请先选择门店");
            }
            Store store = storeMapper.selectById(storeId);
            if (store == null || !user.getTenantId().equals(store.getTenantId())
                || !user.getMerchantId().equals(store.getMerchantId())) {
                throw new ServiceException("无权访问该门店", 403);
            }
            effectiveStoreId = storeId;
        }
        List<Salesperson> list = salespersonService.listByStore(effectiveStoreId);
        if (!StoreIdentities.STORE.equals(user.getIdentity())) {
            list = list.stream().filter(staff -> "0".equals(staff.getStatus())).toList();
        }
        list.forEach(staff -> staff.setPassword(null));
        return R.ok(list);
    }

    /**
     * 新增店员（仅门店账号）
     */
    @PostMapping
    public R<Void> add(@RequestBody Map<String, String> body) {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(StoreIdentities.STORE);
        salespersonService.add(user.getStoreId(), user.getTenantId(), body.get("name"), body.get("password"));
        return R.ok();
    }

    /**
     * 停用(软删)/启用（仅门店账号）
     */
    @PutMapping("/status/{id}/{status}")
    public R<Void> changeStatus(@PathVariable Long id, @PathVariable String status) {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(StoreIdentities.STORE);
        if (!StringUtils.equalsAny(status, "0", "1")) {
            throw new org.dromara.common.core.exception.ServiceException("状态值不正确");
        }
        salespersonService.changeStatus(id, user.getStoreId(), status);
        return R.ok();
    }

    /**
     * 设为默认店员（仅门店账号）
     */
    @PutMapping("/default/{id}")
    public R<Void> setDefault(@PathVariable Long id) {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(StoreIdentities.STORE);
        salespersonService.setDefault(id, user.getStoreId());
        return R.ok();
    }

    /**
     * 重置店员密码（仅门店账号）
     */
    @PutMapping("/reset-password/{id}")
    public R<Void> resetPassword(@PathVariable Long id, @RequestBody Map<String, String> body) {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(StoreIdentities.STORE);
        salespersonService.resetPassword(id, user.getStoreId(), body.get("password"));
        return R.ok();
    }
}
