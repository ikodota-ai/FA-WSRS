package org.dromara.fawrs.masterdata.controller;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.masterdata.domain.Product;
import org.dromara.fawrs.masterdata.dto.ProductImportResult;
import org.dromara.fawrs.masterdata.dto.ProductSaveBody;
import org.dromara.fawrs.masterdata.service.ProductImportService;
import org.dromara.fawrs.masterdata.service.ProductService;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import cn.dev33.satoken.annotation.SaCheckPermission;

/**
 * 商品资料（批发商后台）
 */
@RestController
@RequestMapping("/fawrs/product")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:product:list")
public class ProductController {

    private final ProductService productService;
    private final ProductImportService importService;

    @GetMapping("/list")
    public TableDataInfo<Product> list(@RequestParam(required = false) String keyword, PageQuery pageQuery) {
        return productService.pageList(keyword, pageQuery);
    }

    @GetMapping("/{id}")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        return R.ok(productService.detail(id));
    }

    @PostMapping
    public R<Long> save(@RequestBody ProductSaveBody body) {
        return R.ok(productService.save(body, "manual"));
    }

    @GetMapping("/import/template")
    public void importTemplate(HttpServletResponse response) throws IOException {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment; filename=product-import-template.xlsx");
        importService.downloadTemplate(response.getOutputStream());
    }

    @PostMapping("/import")
    public R<ProductImportResult> importProducts(@RequestPart("file") MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            return R.fail("请上传 Excel 文件");
        }
        try (InputStream inputStream = file.getInputStream()) {
            return R.ok("导入完成", importService.importExcel(inputStream));
        }
    }

    @PutMapping("/status/{id}/{status}")
    public R<Void> changeStatus(@PathVariable Long id, @PathVariable String status) {
        productService.changeStatus(id, status);
        return R.ok();
    }
}
