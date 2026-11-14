package org.dromara.fawrs.qrcode.controller;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.fawrs.qrcode.service.WeworkCallbackService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 企微「联系我」回调（免登录；企微管理后台按租户配置 URL：/fawrs/qrcode/wework/callback?tenantId=X）
 * GET=URL 有效性验证（echostr 解密原样返回）；POST=事件推送（add_external_contact → 欢迎语引导领奖）
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/fawrs/qrcode/wework")
public class WeworkCallbackController {

    private final WeworkCallbackService callbackService;

    /**
     * URL 有效性验证（保存回调配置时企微发起）
     */
    @GetMapping(value = "/callback", produces = "text/plain;charset=UTF-8")
    public String verify(@RequestParam String tenantId,
                         @RequestParam("msg_signature") String msgSignature,
                         @RequestParam String timestamp, @RequestParam String nonce,
                         @RequestParam String echostr) {
        return callbackService.verifyUrl(tenantId, msgSignature, timestamp, nonce, echostr);
    }

    /**
     * 事件推送（应答字面量 success，否则企微判定失败重推）
     */
    @PostMapping(value = "/callback", produces = "text/plain;charset=UTF-8")
    public String event(@RequestParam String tenantId,
                        @RequestParam("msg_signature") String msgSignature,
                        @RequestParam String timestamp, @RequestParam String nonce,
                        @RequestBody(required = false) String postXml) {
        try {
            callbackService.onEvent(tenantId, msgSignature, timestamp, nonce, postXml);
        } catch (Exception e) {
            // 应答 success 防重推；异常记日志
            log.warn("[企微回调] 事件处理异常 tenant={} err={}", tenantId, e.getMessage());
        }
        return "success";
    }
}
