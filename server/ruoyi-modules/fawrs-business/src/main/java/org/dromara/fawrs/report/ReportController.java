package org.dromara.fawrs.report;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.excel.utils.ExcelUtil;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import cn.dev33.satoken.annotation.SaCheckPermission;

/**
 * 销售报表（批发商后台）：趋势/排行/占比/销售单导出
 */
@RestController
@RequestMapping("/fawrs/report")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:report:list")
public class ReportController {

    private final ReportService reportService;

    /**
     * 按日趋势（缺失日期补零）
     */
    @GetMapping("/trend")
    public R<List<Map<String, Object>>> trend(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return R.ok(reportService.trend(startDate, endDate));
    }

    /**
     * 排行（dimension: store门店/product商品/salesperson营业员）
     */
    @GetMapping("/rank")
    public R<List<Map<String, Object>>> rank(@RequestParam(defaultValue = "store") String dimension,
                                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return R.ok(reportService.rank(dimension, startDate, endDate));
    }

    /**
     * 占比（TOP5 + 其他；dimension: store/product）
     */
    @GetMapping("/share")
    public R<List<Map<String, Object>>> share(@RequestParam(defaultValue = "store") String dimension,
                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return R.ok(reportService.share(dimension, startDate, endDate));
    }

    /**
     * 销售单导出（FastExcel）
     */
    @PostMapping("/export")
    public void export(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                       HttpServletResponse response) {
        ExcelUtil.exportExcel(reportService.exportOrders(startDate, endDate), "销售单", SaleOrderExportVo.class, response);
    }
}
