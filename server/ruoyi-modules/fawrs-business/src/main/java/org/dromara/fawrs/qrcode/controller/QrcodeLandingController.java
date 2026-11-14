package org.dromara.fawrs.qrcode.controller;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.dromara.fawrs.qrcode.service.LandingModel;
import org.dromara.fawrs.qrcode.service.QrcodeLandingService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 领奖落地 H5（免登录，PRD §18.7；微信/企业微信内置浏览器打开）：
 * r=落地页（验签+状态文案+溯源+引导加企微）；wework/mock-add=Mock 加企微回调（欢迎语推领奖链接）；
 * claim=领奖页（uid 模拟企微 OAuth）；claim/do=执行领取。
 * 真实企微「联系我」/OAuth/红包通道 11.6 接入（契约《WECHAT-COM-MAPPING.md》）。
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/fawrs/qrcode")
public class QrcodeLandingController {

    private final QrcodeLandingService landingService;

    /**
     * 落地页：顾客微信内扫活码进入
     */
    @GetMapping(value = "/r", produces = "text/html;charset=UTF-8")
    public String landing(@RequestParam(required = false) String c, @RequestParam(required = false) String s,
                          HttpServletRequest request) {
        return page(landingService.landing(c, s, request.getRemoteAddr(), request.getHeader("User-Agent")));
    }

    /**
     * Mock 加企微回调：模拟「联系我」扫码添加 + 欢迎语推领奖链接
     */
    @GetMapping(value = "/wework/mock-add", produces = "text/html;charset=UTF-8")
    public String mockAdd(@RequestParam(required = false) String c, @RequestParam(required = false) String s) {
        String claimUrl;
        try {
            claimUrl = landingService.mockBind(c, s);
        } catch (IllegalArgumentException e) {
            return page(LandingModel.of("error", e.getMessage(), null, List.of(), LandingModel.Brand.fallback()));
        }
        LandingModel model = LandingModel.of("ok", "已添加企业微信（Mock）",
            "欢迎语已发送领奖链接，请在企业微信中打开领取", List.of(), LandingModel.Brand.fallback());
        return page(model.withAction(claimUrl, "打开领奖链接（模拟企微内打开）", false, List.of()));
    }

    /**
     * 领奖页：企微内打开。uid 缺失且消息链路就绪 → 302 企微 OAuth（真实链路）；
     * uid 直传 = Mock 流程（演示/无企微环境）
     */
    @GetMapping(value = "/claim", produces = "text/html;charset=UTF-8")
    public String claim(@RequestParam(required = false) String c, @RequestParam(required = false) String s,
                        @RequestParam(required = false) String uid, HttpServletRequest request) {
        if (uid == null || uid.isBlank()) {
            String oauthUrl = landingService.oauthEntry(c, s);
            if (oauthUrl != null) {
                return redirectPage(oauthUrl);
            }
        }
        return page(landingService.claimPage(c, s, uid, request.getRemoteAddr(), request.getHeader("User-Agent")));
    }

    /**
     * 企微 OAuth 回跳：code 换 external_userid → 自动绑定 → 领奖页
     */
    @GetMapping(value = "/wework/oauth", produces = "text/html;charset=UTF-8")
    public String oauthCallback(@RequestParam(required = false) String code,
                                @RequestParam(required = false) String state,
                                HttpServletRequest request) {
        return page(landingService.oauthCallback(code, state, request.getRemoteAddr(),
            request.getHeader("User-Agent")));
    }

    /**
     * 执行领取（表单 POST）；发放异常事务回滚后独立留失败 claim_log
     */
    @PostMapping(value = "/claim/do", produces = "text/html;charset=UTF-8")
    public String doClaim(@RequestParam(required = false) String c, @RequestParam(required = false) String s,
                          @RequestParam(required = false) String uid, HttpServletRequest request) {
        try {
            return page(landingService.doClaim(c, s, uid, request.getRemoteAddr(), request.getHeader("User-Agent")));
        } catch (QrcodeLandingService.RedpackSendException e) {
            landingService.recordSendFail(c, uid, e.getMessage());
            return page(LandingModel.of("error", "红包发放失败，请稍后再试", null, List.of(),
                LandingModel.Brand.fallback()));
        } catch (Exception e) {
            return page(LandingModel.of("error", "系统繁忙，请稍后再试", null, List.of(), LandingModel.Brand.fallback()));
        }
    }

    /**
     * OAuth 跳转页（meta refresh + JS 双保险，企微内置浏览器自动跳转）
     */
    private String redirectPage(String url) {
        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html><html><head><meta charset=\"utf-8\">")
            .append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
            .append("<meta http-equiv=\"refresh\" content=\"0;url=").append(escape(url)).append("\">")
            .append("<title>\u8df3\u8f6c\u4f01\u4e1a\u5fae\u4fe1\u6388\u6743</title></head>")
            .append("<body style=\"font-family:sans-serif;text-align:center;padding-top:80px\">")
            .append("<p style=\"color:#666\">\u6b63\u5728\u8df3\u8f6c\u4f01\u4e1a\u5fae\u4fe1\u6388\u6743\u2026</p>")
            .append("<script>location.replace(").append(toJsString(url)).append(");</script></body></html>");
        return html.toString();
    }

    private String toJsString(String text) {
        String escaped = text.replace("\\", "\\\\").replace("\"", "\\\"").replace("</", "<\\/");
        return "\"" + escaped + "\"";
    }

    /**
     * 移动页渲染（品牌主题色 + 溯源卡 + 动作按钮）
     */
    private String page(LandingModel model) {
        String color = model.themeColor() == null ? "#2b6cb0" : model.themeColor();
        String badgeColor = switch (model.theme()) {
            case "ok" -> "#1f8a4c";
            case "warn" -> "#b96a1b";
            default -> "#c0392b";
        };
        String badgeText = switch (model.theme()) {
            case "ok" -> "✓";
            case "warn" -> "!";
            default -> "×";
        };
        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html><html><head><meta charset=\"utf-8\">")
            .append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1,maximum-scale=1\">")
            .append("<title>").append(escape(model.brandName())).append("</title></head>")
            .append("<body style=\"margin:0;font-family:-apple-system,sans-serif;background:#f5f6fa\">")
            .append("<div style=\"background:").append(color).append(";padding:28px 20px;color:#fff;text-align:center\">");
        if (model.logo() != null && !model.logo().isBlank()) {
            html.append("<img src=\"").append(escape(model.logo()))
                .append("\" style=\"height:40px;border-radius:8px;background:#fff;padding:4px\" alt=\"\">");
        }
        html.append("<div style=\"font-size:18px;font-weight:600;margin-top:6px\">").append(escape(model.brandName())).append("</div>")
            .append("</div>")
            .append("<div style=\"margin:20px 16px;background:#fff;border-radius:14px;padding:26px 20px;text-align:center;box-shadow:0 4px 16px rgba(31,35,41,.06)\">")
            .append("<div style=\"width:56px;height:56px;line-height:56px;margin:0 auto 14px;border-radius:50%;background:")
            .append(badgeColor).append(";color:#fff;font-size:30px;font-weight:700\">").append(badgeText).append("</div>")
            .append("<div style=\"font-size:19px;font-weight:600;color:#1f2329\">").append(escape(model.title())).append("</div>");
        if (model.detail() != null && !model.detail().isBlank()) {
            html.append("<div style=\"margin-top:10px;font-size:14px;color:#606266;line-height:1.7\">")
                .append(escape(model.detail())).append("</div>");
        }
        if (model.contactQrUrl() != null && !model.contactQrUrl().isBlank()) {
            html.append("<div style=\"margin-top:18px\"><img src=\"").append(escape(model.contactQrUrl()))
                .append("\" style=\"width:180px;height:180px;border-radius:12px\" alt=\"\"></div>")
                .append("<div style=\"margin-top:10px;font-size:13px;color:#909399\">\u957f\u6309\u4e8c\u7ef4\u7801\u9886\u53d6\u73b0\u91d1\u5956\u52b1</div>");
        }
        if (model.actionUrl() != null) {
            if (model.actionPost()) {
                html.append("<form method=\"post\" action=\"").append(escape(model.actionUrl())).append("\">");
                for (String[] hidden : model.actionHidden()) {
                    html.append("<input type=\"hidden\" name=\"").append(escape(hidden[0])).append("\" value=\"")
                        .append(escape(hidden[1])).append("\">");
                }
                html.append("<button type=\"submit\" style=\"margin-top:22px;width:100%;height:46px;border:none;border-radius:23px;background:")
                    .append(color).append(";color:#fff;font-size:16px;font-weight:600\">")
                    .append(escape(model.actionText())).append("</button></form>");
            } else {
                html.append("<a href=\"").append(escape(model.actionUrl()))
                    .append("\" style=\"display:block;margin-top:22px;height:46px;line-height:46px;border-radius:23px;background:")
                    .append(color).append(";color:#fff;font-size:16px;font-weight:600;text-decoration:none\">")
                    .append(escape(model.actionText())).append("</a>");
            }
        }
        html.append("</div>");
        if (model.traceLines() != null && !model.traceLines().isEmpty()) {
            html.append("<div style=\"margin:0 16px 24px;background:#fff;border-radius:14px;padding:18px 20px;box-shadow:0 4px 16px rgba(31,35,41,.06)\">")
                .append("<div style=\"font-size:14px;font-weight:600;color:#1f2329;margin-bottom:10px\">溯源信息</div>");
            for (String line : model.traceLines()) {
                html.append("<div style=\"font-size:13px;color:#606266;line-height:2\">").append(escape(line)).append("</div>");
            }
            html.append("</div>");
        }
        html.append("<div style=\"text-align:center;font-size:12px;color:#a0a4ab;padding-bottom:24px\">一物一码 · 正品保障</div>")
            .append("</body></html>");
        return html.toString();
    }

    private String escape(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
