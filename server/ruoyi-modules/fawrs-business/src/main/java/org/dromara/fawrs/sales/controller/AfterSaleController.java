package org.dromara.fawrs.sales.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.excel.utils.ExcelUtil;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.sales.dto.AfterSaleCodeView;
import org.dromara.fawrs.sales.dto.AfterSaleOrderView;
import org.dromara.fawrs.sales.dto.AfterSaleQuery;
import org.dromara.fawrs.sales.service.AfterSaleQueryService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 售后中心（退货单、码级周期和异常处理）。 */
@Validated
@RestController
@RequestMapping("/fawrs/after-sale")
@RequiredArgsConstructor
public class AfterSaleController {

    private final AfterSaleQueryService afterSaleQueryService;

    @SaCheckPermission("fawrs:afterSale:list")
    @GetMapping("/list")
    public TableDataInfo<AfterSaleOrderView> list(AfterSaleQuery query, PageQuery pageQuery) {
        return afterSaleQueryService.page(query, pageQuery);
    }

    @SaCheckPermission("fawrs:afterSale:export")
    @GetMapping("/export")
    public void export(AfterSaleQuery query, HttpServletResponse response) {
        List<AfterSaleCodeView> rows = afterSaleQueryService.exportRows(query);
        ExcelUtil.exportExcel(rows, "售后码级明细", AfterSaleCodeView.class, response);
    }

    @SaCheckPermission("fawrs:afterSale:list")
    @GetMapping("/{returnId}")
    public R<Map<String, Object>> detail(@PathVariable Long returnId) {
        return R.ok(afterSaleQueryService.detail(returnId));
    }

    @SaCheckPermission("fawrs:afterSale:handle")
    @PostMapping("/reactivate")
    public R<Void> reactivate(@RequestBody ReactivateRequest request) {
        afterSaleQueryService.reactivate(request.codeId(), request.reason());
        return R.ok();
    }

    public record ReactivateRequest(Long codeId, String reason) {
    }
}
