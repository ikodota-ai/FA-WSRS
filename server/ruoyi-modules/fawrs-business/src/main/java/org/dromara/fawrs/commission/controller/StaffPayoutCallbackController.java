package org.dromara.fawrs.commission.controller;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.fawrs.commission.service.StaffPayoutCallbackService;
import org.dromara.fawrs.qrcode.service.WxTransferCallbackException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/fawrs/commission/wx-transfer/callback")
@RequiredArgsConstructor
public class StaffPayoutCallbackController {

    private final StaffPayoutCallbackService callbackService;

    @PostMapping("/{tenantId}")
    public ResponseEntity<Map<String, String>> callback(
        @PathVariable String tenantId,
        @RequestHeader(value = "Wechatpay-Timestamp", required = false) String timestamp,
        @RequestHeader(value = "Wechatpay-Nonce", required = false) String nonce,
        @RequestHeader(value = "Wechatpay-Signature", required = false) String signature,
        @RequestHeader(value = "Wechatpay-Serial", required = false) String serial,
        @RequestBody String body) {
        try {
            callbackService.handle(tenantId, timestamp, nonce, signature, serial, body);
            return ResponseEntity.ok(Map.of("code", "SUCCESS", "message", "成功"));
        } catch (WxTransferCallbackException e) {
            return ResponseEntity.status(e.getHttpStatus())
                .body(Map.of("code", "FAIL", "message", e.getMessage()));
        } catch (Exception e) {
            log.warn("[店员佣金转账回调] 未预期异常 tenant={} type={}",
                tenantId, e.getClass().getSimpleName());
            return ResponseEntity.internalServerError()
                .body(Map.of("code", "FAIL", "message", "回调处理失败"));
        }
    }
}
