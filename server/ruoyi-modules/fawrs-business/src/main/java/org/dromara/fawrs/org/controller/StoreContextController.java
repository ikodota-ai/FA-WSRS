package org.dromara.fawrs.org.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.fawrs.identity.FawrsLoginHelper;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 商家代报时选择名下门店。 */
@RestController
@RequestMapping("/store-api/org/store")
@RequiredArgsConstructor
public class StoreContextController {

    private final StoreMapper storeMapper;

    @GetMapping("/list")
    public R<List<Store>> listMerchantStores() {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(StoreIdentities.MERCHANT);
        List<Store> stores = storeMapper.selectList(new LambdaQueryWrapper<Store>()
            .eq(Store::getTenantId, user.getTenantId())
            .eq(Store::getMerchantId, user.getMerchantId())
            .eq(Store::getStatus, "0")
            .orderByAsc(Store::getId));
        stores.forEach(store -> {
            store.setPassword(null);
            store.setFailedAttempts(null);
            store.setLockedUntil(null);
        });
        return R.ok(stores);
    }
}
