package org.dromara.fawrs.qrcode.controller;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.utils.ServletUtils;
import org.dromara.fawrs.qrcode.dto.QrcodeLocationReportBody;
import org.dromara.fawrs.qrcode.service.QrcodeLocationService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/fawrs/qrcode/location")
public class QrcodeLocationController {

    private final QrcodeLocationService locationService;

    @PostMapping("/report")
    public R<Void> report(@RequestBody(required = false) QrcodeLocationReportBody body,
                          HttpServletRequest request) {
        locationService.report(body, ServletUtils.getClientIP(), request.getHeader("User-Agent"));
        return R.ok();
    }
}
