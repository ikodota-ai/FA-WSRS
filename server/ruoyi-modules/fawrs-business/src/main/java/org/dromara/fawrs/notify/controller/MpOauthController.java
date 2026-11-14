package org.dromara.fawrs.notify.controller;

import lombok.RequiredArgsConstructor;
import org.dromara.fawrs.notify.service.MpOauthService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公众号网页授权回跳（免登录）：snsapi_base 静默授权拿 openid 回写 tenant_notify
 * mock provider 提供 mock-callback 模拟回跳；结果页为纯 HTML（微信内置浏览器打开）
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/fawrs/mp/oauth")
public class MpOauthController {

    private final MpOauthService mpOauthService;

    /**
     * 真实回跳：微信授权完成重定向 ?code=xxx&state=xxx
     */
    @GetMapping(value = "/callback", produces = "text/html;charset=UTF-8")
    public String callback(@RequestParam(required = false) String code, @RequestParam(required = false) String state) {
        String title;
        String detail;
        try {
            mpOauthService.completeByCode(state, code);
            title = "绑定成功";
            detail = "微信通知接收人已绑定，可关闭本页。";
        } catch (Exception e) {
            title = "绑定失败";
            detail = e.getMessage();
        }
        return page(title, detail);
    }

    /**
     * Mock 回跳（仅 mock provider）：模拟微信授权完成
     */
    @GetMapping(value = "/mock-callback", produces = "text/html;charset=UTF-8")
    public String mockCallback(@RequestParam String state) {
        String title;
        String detail;
        try {
            mpOauthService.mockCallback(state);
            title = "绑定成功（Mock）";
            detail = "模拟微信授权完成，openid 已回写，可关闭本页。";
        } catch (Exception e) {
            title = "绑定失败";
            detail = e.getMessage();
        }
        return page(title, detail);
    }

    private String page(String title, String detail) {
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
            + "<title>" + title + "</title></head><body style=\"font-family:sans-serif;text-align:center;padding-top:80px\">"
            + "<h2>" + title + "</h2><p style=\"color:#666\">" + detail + "</p></body></html>";
    }
}
