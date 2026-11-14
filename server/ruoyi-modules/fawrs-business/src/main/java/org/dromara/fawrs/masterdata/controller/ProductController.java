package org.dromara.fawrs.masterdata.controller;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.masterdata.domain.Product;
import org.dromara.fawrs.masterdata.dto.ProductSaveBody;
import org.dromara.fawrs.masterdata.service.ProductService;
import org.springframework.web.bind.annotation.*;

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

    @PutMapping("/status/{id}/{status}")
    public R<Void> changeStatus(@PathVariable Long id, @PathVariable String status) {
        productService.changeStatus(id, status);
        return R.ok();
    }
}
