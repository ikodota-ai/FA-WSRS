package org.dromara.fawrs.sales.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleReturnOrder;
import org.dromara.fawrs.sales.service.SaleReturnService;
import org.dromara.fawrs.sales.service.SaleService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;

/**
 * 销售单据（批发商后台）
 */
@RestController
@RequestMapping("/fawrs/sale")
@RequiredArgsConstructor
public class SaleController {

    private final SaleService saleService;
    private final SaleReturnService saleReturnService;

    /**
     * 退货单分页（批发商后台-退货管理）
     */
    @SaCheckPermission("fawrs:return:list")
    @GetMapping("/return/list")
    public TableDataInfo<SaleReturnOrder> returnList(@RequestParam(required = false) Long orderId,
                                                     @RequestParam(required = false) String type,
                                                     PageQuery pageQuery) {
        return saleReturnService.pageForAdmin(orderId, type, pageQuery);
    }

    /**
     * 退货单详情（含明细与原单号）
     */
    @SaCheckPermission("fawrs:return:list")
    @GetMapping("/return/{id}")
    public R<Map<String, Object>> returnDetail(@PathVariable Long id) {
        return R.ok(saleReturnService.detail(id));
    }

    @SaCheckPermission("fawrs:sale:list")
    @GetMapping("/list")
    public TableDataInfo<SaleOrder> list(@RequestParam(required = false) Long storeId,
                                         @RequestParam(required = false) Long merchantId,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                                         @RequestParam(required = false) String status,
                                         @RequestParam(required = false) String keyword,
                                         @RequestParam(required = false) String businessChannel,
                                         PageQuery pageQuery) {
        return saleService.pageForAdmin(storeId, merchantId, startDate, endDate, status, keyword,
            businessChannel, pageQuery);
    }

    @SaCheckPermission("fawrs:sale:list")
    @GetMapping("/{id}")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        return R.ok(saleService.detail(id, null));
    }
}
