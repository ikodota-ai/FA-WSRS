package org.dromara.fawrs.qrcode.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.qrcode.dto.QrcodePaymentQuery;
import org.dromara.fawrs.qrcode.dto.QrcodePaymentView;
import org.dromara.fawrs.qrcode.service.QrcodePaymentService;
import org.dromara.fawrs.qrcode.service.QrcodeRecordService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/fawrs/qrcode/payment")
@RequiredArgsConstructor
@SaCheckPermission("fawrs:qrcode:list")
public class QrcodePaymentController {

    private final QrcodeRecordService recordService;
    private final QrcodePaymentService paymentService;

    @GetMapping("/page")
    public TableDataInfo<QrcodePaymentView> page(QrcodePaymentQuery query, PageQuery pageQuery) {
        return recordService.paymentPage(query, pageQuery);
    }

    @GetMapping("/{id}")
    public R<QrcodePaymentView> detail(@PathVariable Long id) {
        return R.ok(recordService.paymentDetail(id));
    }

    @PostMapping("/{id}/sync")
    @SaCheckPermission("fawrs:qrcode:edit")
    public R<QrcodePaymentView> sync(@PathVariable Long id) {
        recordService.requireSyncablePayment(id);
        paymentService.syncOrder(id);
        return R.ok(recordService.paymentDetail(id));
    }

    @GetMapping("/export")
    @SaCheckPermission("fawrs:qrcode:export")
    public void export(QrcodePaymentQuery query, HttpServletResponse response) {
        recordService.exportPayments(query, response);
    }
}
