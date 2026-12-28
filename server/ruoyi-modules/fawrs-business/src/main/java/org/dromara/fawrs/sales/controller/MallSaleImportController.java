package org.dromara.fawrs.sales.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.sales.domain.SaleImportBatch;
import org.dromara.fawrs.sales.dto.MallSaleImportResult;
import org.dromara.fawrs.sales.service.MallSaleImportService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

/**
 * 第三方商城销售 Excel 补报。
 */
@RestController
@RequestMapping("/fawrs/mall-sale")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:mallSale:import")
public class MallSaleImportController {

    private final MallSaleImportService importService;

    @GetMapping("/import/template")
    public void template(HttpServletResponse response) throws IOException {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment; filename=mall-sale-import-template.xlsx");
        importService.downloadTemplate(response.getOutputStream());
    }

    @PostMapping("/import")
    public R<MallSaleImportResult> importExcel(@RequestPart("file") MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            return R.fail("请上传 Excel 文件");
        }
        try (InputStream inputStream = file.getInputStream()) {
            return R.ok("导入处理完成", importService.importExcel(inputStream, file.getOriginalFilename()));
        }
    }

    @GetMapping("/batch/page")
    public TableDataInfo<SaleImportBatch> page(PageQuery pageQuery) {
        return importService.page(pageQuery);
    }

    @GetMapping("/batch/{id}")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        return R.ok(importService.detail(id));
    }
}
