package org.dromara.fawrs.sales.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.identity.FawrsLoginHelper;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.service.WarehouseAccessService;
import org.dromara.fawrs.sales.dto.WarehouseScanBody;
import org.dromara.fawrs.sales.dto.WarehouseShipBody;
import org.dromara.fawrs.sales.dto.WarehouseReturnScanBody;
import org.dromara.fawrs.sales.dto.SaleReturnBody;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.service.WarehouseOrderQueryService;
import org.dromara.fawrs.sales.service.WarehouseReturnService;
import org.dromara.fawrs.sales.service.WarehouseShipService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Validated
@RestController
@RequestMapping("/store-api/warehouse")
@RequiredArgsConstructor
public class StoreWarehouseController {

    private final WarehouseAccessService warehouseAccess;
    private final WarehouseShipService warehouseShipService;
    private final WarehouseReturnService warehouseReturnService;
    private final WarehouseOrderQueryService warehouseOrderQueryService;

    @GetMapping("/options")
    public R<List<Store>> options() {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(StoreIdentities.EMPLOYEE);
        List<Store> warehouses = warehouseAccess.visibleWarehouses(user.getUserId());
        warehouses.forEach(warehouse -> warehouse.setPassword(null));
        return R.ok(warehouses);
    }

    @PostMapping("/scan")
    @SaCheckPermission("fawrs:warehouse:ship")
    public R<Map<String, Object>> scan(@Validated @RequestBody WarehouseScanBody body,
                                       HttpServletRequest request) {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(StoreIdentities.EMPLOYEE);
        return R.ok(warehouseShipService.scan(user, body.getWarehouseId(), body.getContent(),
            request.getRemoteAddr(), request.getHeader("User-Agent")));
    }

    @PostMapping("/ship")
    @SaCheckPermission("fawrs:warehouse:ship")
    public R<Map<String, Object>> ship(@Validated @RequestBody WarehouseShipBody body) {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(StoreIdentities.EMPLOYEE);
        return R.ok(warehouseShipService.ship(user, body));
    }

    @PostMapping("/return/scan")
    @SaCheckPermission("fawrs:warehouse:return")
    public R<Map<String, Object>> scanReturn(@Validated @RequestBody WarehouseReturnScanBody body,
                                             HttpServletRequest request) {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(StoreIdentities.EMPLOYEE);
        return R.ok(warehouseReturnService.scan(user, body,
            request.getRemoteAddr(), request.getHeader("User-Agent")));
    }

    @PostMapping("/return")
    @SaCheckPermission("fawrs:warehouse:return")
    public R<Map<String, Object>> submitReturn(@Validated @RequestBody SaleReturnBody body) {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(StoreIdentities.EMPLOYEE);
        return R.ok(warehouseReturnService.submit(user, body));
    }

    @GetMapping("/order/page")
    @SaCheckPermission(value = {"fawrs:warehouse:ship", "fawrs:warehouse:return"}, mode = SaMode.OR)
    public TableDataInfo<SaleOrder> orderPage(
        @RequestParam Long warehouseId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
        @RequestParam(required = false) String status,
        @RequestParam(required = false) String keyword,
        PageQuery pageQuery) {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(StoreIdentities.EMPLOYEE);
        return warehouseOrderQueryService.page(user, warehouseId, startDate, endDate,
            status, keyword, pageQuery);
    }

    @GetMapping("/order/{id}")
    @SaCheckPermission(value = {"fawrs:warehouse:ship", "fawrs:warehouse:return"}, mode = SaMode.OR)
    public R<Map<String, Object>> orderDetail(@PathVariable Long id) {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(StoreIdentities.EMPLOYEE);
        return R.ok(warehouseOrderQueryService.detail(user, id));
    }
}
