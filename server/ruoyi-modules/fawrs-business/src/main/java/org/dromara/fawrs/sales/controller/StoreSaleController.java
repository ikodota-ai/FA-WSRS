package org.dromara.fawrs.sales.controller;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.identity.FawrsLoginHelper;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.masterdata.domain.Product;
import org.dromara.fawrs.masterdata.domain.ProductSku;
import org.dromara.fawrs.masterdata.service.ProductService;
import org.dromara.fawrs.sales.domain.SaleOrder;
import jakarta.servlet.http.HttpServletRequest;
import org.dromara.fawrs.qrcode.service.QrcodeScanService;
import org.dromara.fawrs.sales.dto.SaleReturnBody;
import org.dromara.fawrs.sales.dto.SaleReturnScanBody;
import org.dromara.fawrs.sales.dto.SaleScanBody;
import org.dromara.fawrs.sales.dto.SaleSubmitBody;
import org.dromara.fawrs.sales.service.SaleReturnService;
import org.dromara.fawrs.sales.service.SaleService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * 门店端-销售单据（即扫即报、查单）
 */
@Validated
@RestController
@RequestMapping("/store-api/sale")
@RequiredArgsConstructor
public class StoreSaleController {

    private final SaleService saleService;
    private final ProductService productService;
    private final SaleReturnService saleReturnService;
    private final QrcodeScanService qrcodeScanService;

    /**
     * 退货/作废（幂等；store/staff 可操作；商家只读不可）
     */
    @PostMapping("/return")
    public R<Map<String, Object>> submitReturn(@Validated @RequestBody SaleReturnBody body) {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(StoreIdentities.STORE, StoreIdentities.STAFF);
        return R.ok(saleReturnService.submitReturn(user, body));
    }

    /** 退货扫码校验（不改变码状态）。 */
    @PostMapping("/return/scan")
    public R<Map<String, Object>> scanReturnCode(@Validated @RequestBody SaleReturnScanBody body) {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(StoreIdentities.STORE, StoreIdentities.STAFF);
        return R.ok(saleReturnService.scanReturnCode(user, body));
    }

    /**
     * 条码解析（扫码页即扫即显：商品/SKU/零售价快照）
     */
    @GetMapping("/resolve/{barcode}")
    public R<Map<String, Object>> resolve(@PathVariable String barcode) {
        FawrsLoginHelper.current();
        Map<String, Object> hit = productService.findByBarcode(barcode);
        if (hit == null) {
            throw new ServiceException("条码未建档：" + barcode);
        }
        Product product = (Product) hit.get("product");
        ProductSku sku = (ProductSku) hit.get("sku");
        Map<String, Object> data = new HashMap<>();
        data.put("barcode", hit.get("barcode"));
        data.put("productCode", product.getCode());
        data.put("productName", product.getName());
        data.put("colorName", sku.getColorName());
        data.put("sizeName", sku.getSizeName());
        data.put("retailPrice", product.getRetailPrice());
        return R.ok(data);
    }

    /**
     * 扫码解析分流（普通条码 / 活码URL；活码验签+状态检查+scan_log 留痕，命中返回商品快照+唯一值）
     */
    @PostMapping("/scan")
    public R<Map<String, Object>> scan(@Validated @RequestBody SaleScanBody body, HttpServletRequest request) {
        StoreLoginUser user = FawrsLoginHelper.current();
        return R.ok(qrcodeScanService.scan(user, body.getContent(), request.getRemoteAddr(),
            request.getHeader("User-Agent")));
    }

    /** 报销售提交（幂等；商家必须选择名下门店，店员归属强制本人）。 */
    @PostMapping("/submit")
    public R<Map<String, Object>> submit(@Validated @RequestBody SaleSubmitBody body) {
        StoreLoginUser user = FawrsLoginHelper.requireIdentity(
            StoreIdentities.MERCHANT, StoreIdentities.STORE, StoreIdentities.STAFF);
        return R.ok(saleService.submit(user, body));
    }

    /**
     * 分页查单（store/staff 看本店，merchant 看名下）
     */
    @GetMapping("/page")
    public TableDataInfo<SaleOrder> page(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                                         @RequestParam(required = false) String status,
                                         PageQuery pageQuery) {
        return saleService.pageForStoreEnd(FawrsLoginHelper.current(), startDate, endDate, status, pageQuery);
    }

    /**
     * 单据详情（含明细与营业员；强制本店/名下范围）
     */
    @GetMapping("/{id}")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        return R.ok(saleService.detail(id, FawrsLoginHelper.current()));
    }
}
