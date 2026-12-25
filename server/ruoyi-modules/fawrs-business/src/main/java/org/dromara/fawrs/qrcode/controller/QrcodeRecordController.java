package org.dromara.fawrs.qrcode.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.log.annotation.Log;
import org.dromara.common.log.enums.BusinessType;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.qrcode.dto.QrcodeCodeDetailView;
import org.dromara.fawrs.qrcode.dto.QrcodeCodeQuery;
import org.dromara.fawrs.qrcode.dto.QrcodeCodeView;
import org.dromara.fawrs.qrcode.dto.QrcodeClaimLogView;
import org.dromara.fawrs.qrcode.dto.QrcodeClaimQuery;
import org.dromara.fawrs.qrcode.dto.QrcodeClaimOwnerBody;
import org.dromara.fawrs.qrcode.dto.QrcodeCustomerIdentityView;
import org.dromara.fawrs.qrcode.dto.QrcodeScanLogView;
import org.dromara.fawrs.qrcode.dto.QrcodeScanQuery;
import org.dromara.fawrs.qrcode.service.QrcodeRecordService;
import org.dromara.fawrs.qrcode.service.QrcodeClaimOwnerService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@RestController
@RequestMapping("/fawrs/qrcode/record")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:qrcode:list")
public class QrcodeRecordController {

    private final QrcodeRecordService recordService;
    private final QrcodeClaimOwnerService claimOwnerService;

    @GetMapping("/code/page")
    public TableDataInfo<QrcodeCodeView> codePage(QrcodeCodeQuery query, PageQuery pageQuery) {
        return recordService.codePage(query, pageQuery);
    }

    @GetMapping("/code/{id}")
    public R<QrcodeCodeDetailView> codeDetail(@PathVariable Long id) {
        return R.ok(recordService.codeDetail(id));
    }

    @PostMapping("/claim-owner/batch")
    @SaCheckPermission("fawrs:qrcode:claimOwner:edit")
    @Log(title = "溯源码领奖归属改派", businessType = BusinessType.UPDATE)
    public R<Integer> reassignClaimOwner(@RequestBody QrcodeClaimOwnerBody body) {
        return R.ok(claimOwnerService.reassign(body));
    }

    @GetMapping("/identity")
    @SaCheckPermission("fawrs:qrcode:identity")
    @Log(title = "溯源顾客完整身份", businessType = BusinessType.OTHER, isSaveResponseData = false)
    public R<QrcodeCustomerIdentityView> identity(@RequestParam String type, @RequestParam Long recordId) {
        return R.ok(recordService.customerIdentity(type, recordId));
    }

    @GetMapping("/scan/page")
    public TableDataInfo<QrcodeScanLogView> scanPage(QrcodeScanQuery query, PageQuery pageQuery) {
        return recordService.scanPage(query, pageQuery);
    }

    @GetMapping("/claim/page")
    public TableDataInfo<QrcodeClaimLogView> claimPage(QrcodeClaimQuery query, PageQuery pageQuery) {
        return recordService.claimPage(query, pageQuery);
    }

    @GetMapping("/code/export")
    @SaCheckPermission("fawrs:qrcode:export")
    public void exportCodes(QrcodeCodeQuery query, HttpServletResponse response) {
        recordService.exportCodes(query, response);
    }

    @GetMapping("/scan/export")
    @SaCheckPermission("fawrs:qrcode:export")
    public void exportScans(QrcodeScanQuery query, HttpServletResponse response) {
        recordService.exportScans(query, response);
    }

    @GetMapping("/claim/export")
    @SaCheckPermission("fawrs:qrcode:export")
    public void exportClaims(QrcodeClaimQuery query, HttpServletResponse response) {
        recordService.exportClaims(query, response);
    }
}
