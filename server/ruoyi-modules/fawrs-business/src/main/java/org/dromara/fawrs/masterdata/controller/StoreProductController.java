package org.dromara.fawrs.masterdata.controller;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.identity.FawrsLoginHelper;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.masterdata.service.ProductService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 门店端-商品（扫码命中）
 */
@RestController
@RequestMapping("/store-api/product")
@RequiredArgsConstructor
public class StoreProductController {

    private final ProductService productService;

    /**
     * 条码查 SKU + 商品（扫码即报：命中即精确到色码）
     */
    @GetMapping("/barcode/{barcode}")
    public R<Map<String, Object>> findByBarcode(@PathVariable String barcode) {
        FawrsLoginHelper.requireIdentity(StoreIdentities.STORE, StoreIdentities.STAFF);
        Map<String, Object> result = productService.findByBarcode(barcode);
        if (result == null) {
            throw new ServiceException("未找到该条码对应商品，请用 OCR 报销售或联系批发商补录", 404);
        }
        return R.ok(result);
    }
}
