package org.dromara.fawrs.qrcode.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.fawrs.qrcode.domain.QrcodePrintTemplate;
import org.dromara.fawrs.qrcode.service.QrcodeLabelImageService;
import org.dromara.fawrs.qrcode.service.QrcodePrintService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/fawrs/qrcode")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:qrcode:list")
public class QrcodePrintController {

    private final QrcodePrintService printService;
    private final QrcodeLabelImageService labelImageService;

    @GetMapping("/print-template/list")
    @SaCheckPermission("fawrs:qrcode:list")
    public R<List<QrcodePrintTemplate>> listTemplates() {
        return R.ok(printService.listTemplates());
    }

    @PostMapping("/print-template")
    @SaCheckPermission("fawrs:qrcode:edit")
    public R<Long> createTemplate(@RequestBody QrcodePrintTemplate template) {
        return R.ok(printService.createTemplate(template));
    }

    @PutMapping("/print-template/{id}")
    @SaCheckPermission("fawrs:qrcode:edit")
    public R<Void> updateTemplate(@PathVariable Long id, @RequestBody QrcodePrintTemplate template) {
        printService.updateTemplate(id, template);
        return R.ok();
    }

    @DeleteMapping("/print-template/{id}")
    @SaCheckPermission("fawrs:qrcode:edit")
    public R<Void> deleteTemplate(@PathVariable Long id) {
        printService.deleteTemplate(id);
        return R.ok();
    }

    @GetMapping(value = "/batch/{batchId}/print.html", produces = MediaType.TEXT_HTML_VALUE + ";charset=UTF-8")
    @SaCheckPermission("fawrs:qrcode:list")
    public String printHtml(@PathVariable Long batchId,
                            @RequestParam(required = false) Long templateId,
                            @RequestParam(required = false) Long skuId,
                            @RequestParam(required = false) Long seqStart,
                            @RequestParam(required = false) Long seqEnd) {
        StpUtil.checkLogin();
        StpUtil.checkPermission("fawrs:qrcode:list");
        return printService.renderHtml(batchId, templateId, skuId, seqStart, seqEnd);
    }

    @RequestMapping(value = "/batch/{batchId}/label-images.zip", method = {RequestMethod.GET, RequestMethod.POST})
    @SaCheckPermission("fawrs:qrcode:list")
    public void downloadLabelImages(@PathVariable Long batchId,
                                    @RequestParam(required = false) Long templateId,
                                    @RequestParam(required = false) Long skuId,
                                    @RequestParam(required = false) Long seqStart,
                                    @RequestParam(required = false) Long seqEnd,
                                    HttpServletResponse response) throws Exception {
        labelImageService.downloadZip(batchId, templateId, skuId, seqStart, seqEnd, response);
    }
}
