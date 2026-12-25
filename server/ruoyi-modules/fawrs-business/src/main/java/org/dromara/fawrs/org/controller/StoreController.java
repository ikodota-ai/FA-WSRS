package org.dromara.fawrs.org.controller;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.dto.StoreAddBody;
import org.dromara.fawrs.org.service.StoreService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import cn.dev33.satoken.annotation.SaCheckPermission;

/**
 * 门店管理（批发商后台）
 */
@RestController
@RequestMapping("/fawrs/org/store")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:store:list")
public class StoreController {

    private final StoreService storeService;

    @GetMapping("/list")
    public TableDataInfo<Store> list(@RequestParam(required = false) Long merchantId,
                                     @RequestParam(required = false) String keyword,
                                     @RequestParam(required = false) String status,
                                     PageQuery pageQuery) {
        return storeService.pageList(merchantId, keyword, status, pageQuery);
    }

    @GetMapping("/{id}")
    public R<Store> getInfo(@PathVariable Long id) {
        return R.ok(storeService.getById(id));
    }

    @PostMapping
    public R<Void> add(@RequestBody StoreAddBody body) {
        storeService.add(body, body.getRawPassword());
        return R.ok();
    }

    @PutMapping
    public R<Void> edit(@RequestBody Store store) {
        storeService.edit(store);
        return R.ok();
    }

    @PutMapping("/status/{id}/{status}")
    public R<Void> changeStatus(@PathVariable Long id, @PathVariable String status) {
        storeService.changeStatus(id, status);
        return R.ok();
    }

    @PutMapping("/reset-password/{id}")
    public R<Void> resetPassword(@PathVariable Long id, @RequestBody Map<String, String> body) {
        storeService.resetPassword(id, body.get("password"));
        return R.ok();
    }

    @PutMapping("/claim-owner/{storeId}/{id}")
    public R<Void> setClaimOwner(@PathVariable Long storeId, @PathVariable Long id) {
        storeService.setAccountSalesperson(storeId, id);
        return R.ok();
    }
}
