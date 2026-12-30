package org.dromara.fawrs.mall.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.mall.dto.MallOrderActionBody;
import org.dromara.fawrs.mall.dto.MallOrderImportResult;
import org.dromara.fawrs.mall.service.MallOrderImportService;
import org.dromara.fawrs.mall.service.MallOrderService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

@RestController
@RequestMapping("/fawrs/mall-order")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:mallOrder:list")
public class MallOrderController {

    private final MallOrderImportService importService;
    private final MallOrderService orderService;

    @GetMapping("/page")
    public TableDataInfo<Map<String, Object>> page(PageQuery pageQuery,
                                                   @RequestParam(required = false) String status,
                                                   @RequestParam(required = false) String keyword) {
        return orderService.page(pageQuery, status, keyword);
    }

    @GetMapping("/{id}")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        return R.ok(orderService.detail(id));
    }

    @PostMapping("/import")
    @SaCheckPermission("fawrs:mallOrder:import")
    public R<MallOrderImportResult> importExcel(@RequestPart("file") MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            return R.fail("请上传 Excel 文件");
        }
        try (InputStream inputStream = file.getInputStream()) {
            return R.ok("导入处理完成", importService.importExcel(inputStream, file.getOriginalFilename()));
        }
    }

    @GetMapping("/import/template")
    public void template(HttpServletResponse response) throws IOException {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
            "attachment; filename=mall-order-fulfillment-template.xlsx");
        importService.downloadTemplate(response.getOutputStream());
    }

    @GetMapping("/batch/page")
    public TableDataInfo<?> batchPage(PageQuery pageQuery) {
        return importService.pageBatches(pageQuery);
    }

    @GetMapping("/batch/{batchId}")
    public R<Map<String, Object>> batchDetail(@PathVariable Long batchId) {
        return R.ok(importService.batchDetail(batchId));
    }

    @PostMapping("/batch/{batchId}/reprocess-skipped")
    @SaCheckPermission("fawrs:mallOrder:import")
    public R<Integer> reprocessSkipped(@PathVariable Long batchId) {
        return R.ok("处理完成", importService.reprocessSkipped(batchId));
    }

    @PostMapping("/{id}/cancel")
    @SaCheckPermission("fawrs:mallOrder:cancel")
    public R<Void> cancel(@PathVariable Long id, @RequestBody MallOrderActionBody body) {
        orderService.cancel(id, body == null ? null : body.getReason());
        return R.ok();
    }

    @PostMapping("/{id}/close-remainder")
    @SaCheckPermission("fawrs:mallOrder:cancel")
    public R<Void> closeRemainder(@PathVariable Long id, @RequestBody MallOrderActionBody body) {
        orderService.closeRemainder(id, body == null ? null : body.getReason());
        return R.ok();
    }

    @PostMapping("/item/{itemId}/adjust")
    @SaCheckPermission("fawrs:mallOrder:adjust")
    public R<Void> adjust(@PathVariable Long itemId, @RequestBody MallOrderActionBody body) {
        orderService.adjustItem(itemId, body == null ? null : body.getOrderedQty(),
            body == null ? null : body.getReason());
        return R.ok();
    }
}
