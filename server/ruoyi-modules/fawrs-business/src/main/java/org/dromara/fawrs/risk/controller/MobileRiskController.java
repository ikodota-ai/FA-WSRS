package org.dromara.fawrs.risk.controller;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.identity.FawrsLoginHelper;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.risk.domain.QrcodeRiskAlert;
import org.dromara.fawrs.risk.service.MobileRiskService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Map;

@RestController
@RequestMapping("/fawrs/risk/mobile/alerts")
@RequiredArgsConstructor
public class MobileRiskController {

    private final MobileRiskService mobileRiskService;

    @GetMapping
    public TableDataInfo<QrcodeRiskAlert> alerts(
        @RequestParam(required = false) String type,
        @RequestParam(required = false) String status,
        @RequestParam(required = false) String keyword,
        @RequestParam(required = false) String startDate,
        @RequestParam(required = false) String endDate,
        PageQuery pageQuery) {
        return mobileRiskService.page(currentUser(), type, status, keyword,
            startDate, endDate, pageQuery);
    }

    @GetMapping("/{id}")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        return R.ok(mobileRiskService.detail(currentUser(), id));
    }

    @PostMapping("/{id}/release")
    public R<Void> release(@PathVariable Long id, @RequestBody(required = false) ReleaseBody body,
                           HttpServletRequest request) {
        mobileRiskService.release(currentUser(), id, body == null ? null : body.reason(),
            request, LocalDateTime.now());
        return R.ok();
    }

    private StoreLoginUser currentUser() {
        return FawrsLoginHelper.requireIdentity(StoreIdentities.EMPLOYEE);
    }

    public record ReleaseBody(String reason) {
    }
}
