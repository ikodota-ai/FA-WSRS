package org.dromara.fawrs.qrcode.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.dto.CustomerPrizeView;
import org.dromara.fawrs.qrcode.service.QrcodeClaimTicketService;
import org.dromara.fawrs.qrcode.service.QrcodeCustomerSessionService;
import org.dromara.fawrs.qrcode.service.LandingModel;
import org.dromara.fawrs.qrcode.service.QrcodeCustomerPrizeService;
import org.dromara.fawrs.qrcode.service.QrcodeLandingService;
import org.dromara.fawrs.qrcode.service.QrcodePrizeListRenderer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;
import java.util.Map;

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
    private final QrcodeCustomerSessionService customerSessionService;
    private final QrcodeCustomerPrizeService customerPrizeService;
    private final QrcodeClaimTicketService claimTicketService;
    private final QrcodePrizeListRenderer prizeListRenderer;

    /**
     * 落地页：顾客微信内扫活码进入
     */
    @GetMapping(value = "/r", produces = "text/html;charset=UTF-8")
    public String landing(@RequestParam(required = false) String c, @RequestParam(required = false) String s,
                          @CookieValue(value = QrcodeCustomerSessionService.SESSION_COOKIE, required = false)
                          String sessionId,
                          HttpServletRequest request, HttpServletResponse response) throws java.io.IOException {
        String oauthUrl = landingService.oauthStartUrl(c, s, sessionId);
        if (oauthUrl != null) {
            response.sendRedirect(oauthUrl);
            return null;
        }
        return page(landingService.landing(c, s, sessionId,
            request.getRemoteAddr(), request.getHeader("User-Agent")));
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
                        @RequestParam(required = false) String uid,
                        @CookieValue(value = QrcodeCustomerSessionService.SESSION_COOKIE, required = false)
                        String sessionId,
                        HttpServletRequest request) {
        return page(landingService.claimPage(c, s, uid, sessionId,
            request.getRemoteAddr(), request.getHeader("User-Agent")));
    }

    @GetMapping(value = "/claim/ticket", produces = "text/html;charset=UTF-8")
    public String claimTicket(@RequestParam(required = false) String token, HttpServletRequest request) {
        return page(landingService.ticketPage(token, request.getRemoteAddr(), request.getHeader("User-Agent")));
    }

    @GetMapping(value = "/prizes", produces = "text/html;charset=UTF-8")
    public String prizes(@RequestParam(required = false) String c,
                         @RequestParam(required = false) String s,
                         @RequestParam(required = false) String status,
                         @CookieValue(value = QrcodeCustomerSessionService.SESSION_COOKIE, required = false)
                         String sessionId,
                         HttpServletResponse response) throws IOException {
        var customer = customerSessionService.currentCustomer(sessionId).orElse(null);
        if (customer == null) {
            String oauthUrl = landingService.oauthStartUrl(c, s, sessionId);
            if (oauthUrl != null) {
                response.sendRedirect(oauthUrl);
                return null;
            }
            return page(LandingModel.of("warn", "请先扫码识别身份",
                "请扫描商品溯源码，完成企业微信授权后查看我的奖品", List.of(), LandingModel.Brand.fallback()));
        }
        List<CustomerPrizeView> prizes = customerPrizeService.listForCustomer(
            customer.getTenantId(), customer.getId());
        if (StringUtils.isNotBlank(status)) {
            prizes = prizes.stream().filter(prize -> {
                if ("CLAIMED".equals(status)) {
                    return "CLAIMED".equals(prize.displayStatus())
                        || "CLAIMED_RETURNED".equals(prize.displayStatus());
                }
                return status.equals(prize.displayStatus());
            }).toList();
        }
        return prizeListRenderer.render(landingService.brandForTenant(customer.getTenantId()), prizes, status);
    }

    @GetMapping(value = "/claim/result", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> claimResult(@RequestParam(required = false) Long codeId,
                                          @RequestParam(required = false) String token,
                                          @CookieValue(value = QrcodeCustomerSessionService.SESSION_COOKIE,
                                              required = false) String sessionId) {
        try {
            if (StringUtils.isNotBlank(token)) {
                var ticket = claimTicketService.parse(token);
                QrcodeUniqueCode code = claimTicketService.codeByIdGlobal(ticket.codeId());
                if (code == null) {
                    throw new ServiceException("溯源码不存在", 404);
                }
                return ResponseEntity.ok(customerPrizeService.resultForBind(
                    code.getTenantId(), ticket.codeId(), ticket.bindId()));
            }
            var customer = customerSessionService.currentCustomer(sessionId)
                .orElseThrow(() -> new ServiceException("会话已失效，请重新扫码", 403));
            return ResponseEntity.ok(customerPrizeService.resultForCustomer(
                customer.getTenantId(), customer.getId(), codeId));
        } catch (ServiceException ex) {
            int httpStatus = Integer.valueOf(404).equals(ex.getCode()) ? 404 : 403;
            return ResponseEntity.status(httpStatus).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("code", httpStatus, "msg", StringUtils.defaultIfBlank(
                    ex.getMessage(), "无权查看该奖品")));
        } catch (Exception ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("code", 403, "msg", "领取凭证无效或已过期"));
        }
    }

    /**
     * 企微 OAuth 回跳：code 换 external_userid → 自动绑定 → 领奖页
     */
    @GetMapping(value = "/wework/oauth", produces = "text/html;charset=UTF-8")
    public String oauthCallback(@RequestParam(required = false) String code,
                                @RequestParam(required = false) String state,
                                HttpServletRequest request, HttpServletResponse response) throws java.io.IOException {
        QrcodeLandingService.OAuthCallbackResult result = landingService.oauthCallback(
            code, state, request.getRemoteAddr(), request.getHeader("User-Agent"));
        if (result.errorModel() != null) {
            return page(result.errorModel());
        }
        ResponseCookie cookie = ResponseCookie.from(QrcodeCustomerSessionService.SESSION_COOKIE, result.sessionId())
            .httpOnly(true)
            .sameSite("Lax")
            .secure(request.isSecure())
            .path("/fawrs/qrcode")
            .maxAge(QrcodeCustomerSessionService.SESSION_TTL)
            .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        response.sendRedirect(result.redirectUrl());
        return null;
    }

    /**
     * 执行领取（表单 POST）；发放异常事务回滚后独立留失败 claim_log
     */
    @PostMapping(value = "/claim/do", produces = "text/html;charset=UTF-8")
    public String doClaim(@RequestParam(required = false) String c, @RequestParam(required = false) String s,
                          @RequestParam(required = false) String uid,
                          @RequestParam(required = false) String token, HttpServletRequest request) {
        try {
            return page(landingService.doClaim(c, s, uid, token, request.getRemoteAddr(),
                request.getHeader("User-Agent")));
        } catch (QrcodeLandingService.RedpackSendException e) {
            landingService.recordSendFail(c, uid, e.getMessage());
            return page(LandingModel.of("error", "红包发放失败，请稍后再试", null, List.of(),
                LandingModel.Brand.fallback()));
        } catch (ServiceException e) {
            return page(LandingModel.of("warn", "暂时无法领取",
                StringUtils.defaultIfBlank(e.getMessage(), "请稍后再试或联系购买门店"),
                List.of(), LandingModel.Brand.fallback()));
        } catch (Exception e) {
            return page(LandingModel.of("error", "系统繁忙，请稍后再试", null, List.of(), LandingModel.Brand.fallback()));
        }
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
        boolean locationUi = model.locationPolicy() != null
            && !"DISABLED".equals(model.locationPolicy())
            && "/fawrs/qrcode/claim/do".equals(model.actionUrl());
        boolean locationLocked = locationUi && "REQUIRED".equals(model.locationPolicy())
            && !model.locationAuthorized();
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
        if (locationUi) {
            boolean required = "REQUIRED".equals(model.locationPolicy());
            html.append("<div id=\"location-panel\" data-policy=\"").append(escape(model.locationPolicy()))
                .append("\" data-authorized=\"").append(model.locationAuthorized())
                .append("\" style=\"margin-top:18px;padding:14px;border-radius:12px;background:#f7f8fa;text-align:left\">")
                .append("<div style=\"font-size:13px;font-weight:600;color:#303133\">领奖位置校验</div>")
                .append("<div style=\"margin-top:6px;font-size:12px;color:#737780;line-height:1.6\">")
                .append(required
                    ? "本活动需授权一次粗略位置用于风控审计；拒绝、超时或不支持定位时不能领取。"
                    : "为防止异常领奖，可授权一次粗略位置用于风控审计；拒绝或失败不影响领取。")
                .append("不持续追踪轨迹，坐标仅保留 3 位小数。</div>")
                .append("<div id=\"location-status\" style=\"margin-top:8px;font-size:12px;color:#909399\" aria-live=\"polite\"></div>")
                .append("<button id=\"location-retry\" type=\"button\" style=\"display:none;margin-top:8px;padding:0;border:none;background:transparent;color:")
                .append(color).append(";font-size:12px\">重新授权定位</button>")
                .append("</div>");
        }
        if (model.transferPackageInfo() != null && !model.transferPackageInfo().isBlank()) {
            String statusUrl = model.actionUrl() == null ? "" : model.actionUrl();
            html.append("<button id=\"transfer-confirm\" type=\"button\" style=\"margin-top:22px;width:100%;height:46px;border:none;border-radius:23px;background:")
                .append(color).append(";color:#fff;font-size:16px;font-weight:600\">确认收款</button>")
                .append("<div style=\"margin-top:10px;font-size:12px;color:#909399\">如未自动拉起微信确认页，请点击上方按钮</div>")
                .append("<script>(function(){")
                .append("var statusUrl='").append(jsEscape(statusUrl)).append("';")
                .append("function refreshResult(){setTimeout(function(){")
                .append("if(statusUrl){window.location.href=statusUrl;}else{window.location.reload();}")
                .append("},1500);}")
                .append("function invokeTransfer(){")
                .append("if(!window.WeixinJSBridge){document.addEventListener('WeixinJSBridgeReady',invokeTransfer,false);return;}")
                .append("WeixinJSBridge.invoke('requestMerchantTransfer',{")
                .append("mchId:'").append(jsEscape(model.transferMchId())).append("',")
                .append("appId:'").append(jsEscape(model.transferAppId())).append("',")
                .append("package:'").append(jsEscape(model.transferPackageInfo())).append("'")
                .append("},function(){refreshResult();});}")
                .append("document.getElementById('transfer-confirm').addEventListener('click',invokeTransfer);")
                .append("invokeTransfer();})();</script>");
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
                html.append("<button type=\"submit\"").append(locationUi ? " id=\"claim-submit\"" : "")
                    .append(locationLocked ? " disabled=\"disabled\"" : "")
                    .append(" style=\"margin-top:22px;width:100%;height:46px;border:none;border-radius:23px;background:")
                    .append(color).append(";color:#fff;font-size:16px;font-weight:600")
                    .append(locationLocked ? ";opacity:.55" : "").append("\">")
                    .append(escape(model.actionText())).append("</button></form>");
            } else {
                html.append("<a href=\"").append(escape(model.actionUrl()))
                    .append("\" style=\"display:block;margin-top:22px;height:46px;line-height:46px;border-radius:23px;background:")
                    .append(color).append(";color:#fff;font-size:16px;font-weight:600;text-decoration:none\">")
                    .append(escape(model.actionText())).append("</a>");
            }
        }
        if (locationUi) {
            appendLocationScript(html);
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
        html.append("<div style=\"text-align:center;margin:0 16px 14px\"><a href=\"/fawrs/qrcode/prizes\" ")
            .append("style=\"color:").append(color).append(";font-size:13px;text-decoration:none\">我的奖品</a></div>");
        html.append("<div style=\"text-align:center;font-size:12px;color:#a0a4ab;padding-bottom:24px\">一物一码 · 正品保障</div>")
            .append("</body></html>");
        return html.toString();
    }

    private void appendLocationScript(StringBuilder html) {
        html.append("<script>(function(){")
            .append("var panel=document.getElementById('location-panel');if(!panel)return;")
            .append("var form=document.querySelector('form[action=\"/fawrs/qrcode/claim/do\"]');")
            .append("var claim=document.getElementById('claim-submit');")
            .append("var statusEl=document.getElementById('location-status');")
            .append("var retry=document.getElementById('location-retry');")
            .append("var policy=panel.getAttribute('data-policy');")
            .append("var cInput=form?form.querySelector('input[name=\"c\"]'):null;")
            .append("var storageKey='fawrs-location-denied:'+(cInput?cInput.value:'unknown');")
            .append("var tried=false;")
            .append("function setStatus(text){if(statusEl)statusEl.textContent=text;}")
            .append("function unlock(){if(claim){claim.disabled=false;claim.style.opacity='1';}}")
            .append("function allowContinue(){if(policy!=='REQUIRED'){unlock();}}")
            .append("function postReport(payload){if(!form)return;")
            .append("['c','s','token','uid'].forEach(function(name){var input=form.querySelector('input[name=\"'+name+'\"]');")
            .append("if(input)payload[name]=input.value;});")
            .append("fetch('/fawrs/qrcode/location/report',{method:'POST',headers:{'Content-Type':'application/json'},")
            .append("body:JSON.stringify(payload),credentials:'same-origin'})")
            .append(".then(function(response){return response.json().catch(function(){return null;}).then(function(body){")
            .append("return {httpOk:response.ok,body:body};});})")
            .append(".then(function(result){var ok=result.httpOk&&result.body&&result.body.code===200;")
            .append("if(payload.status==='AUTHORIZED'&&ok){setStatus('定位已验证，可以继续领取');unlock();}")
            .append("else if(payload.status==='AUTHORIZED'){setStatus((result.body&&result.body.msg)||'定位上报失败，请重试');")
            .append("if(policy!=='REQUIRED')allowContinue();}")
            .append("else{setStatus(policy==='REQUIRED'?'未获得定位，暂时不能领取；请重新授权':'未获得定位，不影响继续领取，可按需重试');")
            .append("allowContinue();}})")
            .append(".catch(function(){setStatus('定位上报失败，请检查网络后重试');allowContinue();});}")
            .append("function reportFailure(status,reason){try{sessionStorage.setItem(storageKey,'1');}catch(e){}")
            .append("if(retry)retry.style.display='block';postReport({status:status,failReason:reason||status});")
            .append("if(policy!=='REQUIRED')allowContinue();}")
            .append("function locate(manual){if(tried&&!manual)return;tried=true;")
            .append("if(!manual){try{if(sessionStorage.getItem(storageKey)==='1'){")
            .append("setStatus(policy==='REQUIRED'?'此前未授权定位，请点击重新授权':'此前未获得定位，可继续领取或重新授权');")
            .append("if(retry)retry.style.display='block';allowContinue();return;}}catch(e){}}")
            .append("if(!navigator.geolocation){reportFailure('UNSUPPORTED','当前浏览器不支持定位');return;}")
            .append("setStatus('正在获取粗略位置…');")
            .append("navigator.geolocation.getCurrentPosition(function(position){")
            .append("try{sessionStorage.removeItem(storageKey);}catch(e){}")
            .append("if(retry)retry.style.display='none';")
            .append("postReport({status:'AUTHORIZED',latitude:position.coords.latitude,")
            .append("longitude:position.coords.longitude,accuracy:Math.round(position.coords.accuracy||0),failReason:null});")
            .append("},function(error){var status=error.code===1?'DENIED':error.code===3?'TIMEOUT':'UNSUPPORTED';")
            .append("reportFailure(status,error.message||status);}," )
            .append("{enableHighAccuracy:false,timeout:5000,maximumAge:300000});}")
            .append("if(retry)retry.addEventListener('click',function(){try{sessionStorage.removeItem(storageKey);}catch(e){}locate(true);});")
            .append("if(panel.getAttribute('data-authorized')==='true'){setStatus('近期已完成定位验证');unlock();}")
            .append("else{locate(false);}")
            .append("})();</script>");
    }

    private String escape(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("'", "&#39;");
    }

    private String jsEscape(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\r", "")
            .replace("\n", "\\n")
            .replace("</", "<\\/");
    }
}
