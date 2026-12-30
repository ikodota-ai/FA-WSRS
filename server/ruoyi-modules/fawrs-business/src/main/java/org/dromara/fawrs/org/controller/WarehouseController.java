package org.dromara.fawrs.org.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.service.WarehouseService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/fawrs/warehouse")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:warehouse:list")
public class WarehouseController {

    private final WarehouseService warehouseService;

    @GetMapping("/page")
    public TableDataInfo<Store> page(@RequestParam(required = false) String keyword,
                                     @RequestParam(required = false) String status,
                                     PageQuery pageQuery) {
        return warehouseService.page(keyword, status, pageQuery);
    }

    @GetMapping("/{id}")
    public R<Store> getInfo(@PathVariable Long id) {
        return R.ok(warehouseService.getById(id));
    }

    @PostMapping
    @SaCheckPermission("fawrs:warehouse:add")
    public R<Void> add(@RequestBody Store store) {
        warehouseService.create(store);
        return R.ok();
    }

    @PutMapping
    @SaCheckPermission("fawrs:warehouse:edit")
    public R<Void> edit(@RequestBody Store store) {
        warehouseService.update(store);
        return R.ok();
    }

    @PutMapping("/status/{id}/{status}")
    @SaCheckPermission("fawrs:warehouse:edit")
    public R<Void> changeStatus(@PathVariable Long id, @PathVariable String status) {
        warehouseService.changeStatus(id, status);
        return R.ok();
    }
}
