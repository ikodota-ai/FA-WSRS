package org.dromara.fawrs.mall.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.identity.FawrsLoginHelper;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.mall.dto.MallShipBody;
import org.dromara.fawrs.mall.service.MallWarehouseShipService;
import org.dromara.fawrs.mall.service.StoreMallOrderQueryService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Validated
@RestController
@RequestMapping("/store-api/mall/order")
@RequiredArgsConstructor
public class StoreMallOrderController {

    private final StoreMallOrderQueryService queryService;
    private final MallWarehouseShipService shipService;

    @GetMapping("/page")
    @SaCheckPermission("fawrs:mallOrder:list")
    public TableDataInfo<Map<String, Object>> page(@RequestParam Long warehouseId,
                                                   @RequestParam(required = false) String status,
                                                   @RequestParam(required = false) String keyword,
                                                   PageQuery pageQuery) {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(StoreIdentities.EMPLOYEE);
        return queryService.page(user, warehouseId, status, keyword, pageQuery);
    }

    @GetMapping("/{orderId}")
    @SaCheckPermission("fawrs:mallOrder:list")
    public R<Map<String, Object>> detail(@PathVariable Long orderId) {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(StoreIdentities.EMPLOYEE);
        return R.ok(queryService.detail(user, orderId));
    }

    @PostMapping("/{orderId}/ship")
    @SaCheckPermission("fawrs:warehouse:ship")
    public R<Map<String, Object>> ship(@PathVariable Long orderId,
                                       @Validated @RequestBody MallShipBody body) {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(StoreIdentities.EMPLOYEE);
        return R.ok(shipService.ship(user, orderId, body));
    }
}
