package org.dromara.fawrs.report;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import cn.dev33.satoken.annotation.SaCheckPermission;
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

/**
 * 销售报表（批发商后台）：趋势/排行/占比/销售单导出
 */
@RestController
@RequestMapping("/fawrs/report")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:report:list")
public class ReportController {

    private final ReportService reportService;
    private final SkuSalesReportService skuSalesReportService;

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

    @GetMapping("/sku-sales")
    @SaCheckPermission("fawrs:report:sku")
    public R<SkuSalesReportService.ReportResult> skuSales(
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
        @RequestParam(required = false) String channel,
        @RequestParam(required = false) String keyword,
        @RequestParam(required = false) String brand,
        @RequestParam(required = false) Long merchantId,
        @RequestParam(required = false) Long storeId,
        @RequestParam(required = false) Long warehouseId) {
        return R.ok(skuSalesReportService.query(startDate, endDate, channel, keyword, brand,
            merchantId, storeId, warehouseId));
    }

    @GetMapping("/sku-matrix")
    @SaCheckPermission("fawrs:report:sku")
    public R<Map<String, Map<String, Integer>>> skuMatrix(
        @RequestParam String productCode,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
        @RequestParam(required = false) String channel,
        @RequestParam(required = false) Long merchantId,
        @RequestParam(required = false) Long storeId,
        @RequestParam(required = false) Long warehouseId) {
        SkuSalesReportService.ReportResult result = skuSalesReportService.query(startDate, endDate,
            channel, productCode, null, merchantId, storeId, warehouseId);
        List<SkuSalesRow> productRows = result.rows().stream()
            .filter(row -> productCode.equals(row.productCode()))
            .toList();
        return R.ok(skuSalesReportService.matrix(productRows));
    }

    @GetMapping("/sku-sales/export")
    @SaCheckPermission("fawrs:report:sku")
    public void exportSkuSales(
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
        @RequestParam(required = false) String channel,
        @RequestParam(required = false) String keyword,
        @RequestParam(required = false) String brand,
        @RequestParam(required = false) Long merchantId,
        @RequestParam(required = false) Long storeId,
        @RequestParam(required = false) Long warehouseId,
        HttpServletResponse response) {
        SkuSalesReportService.ReportResult result = skuSalesReportService.query(startDate, endDate,
            channel, keyword, brand, merchantId, storeId, warehouseId);
        ExcelUtil.exportExcel(skuSalesReportService.exportRows(result.rows()),
            "SKU净销量", SkuSalesExportVo.class, response);
    }
}
