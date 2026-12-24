package org.dromara.fawrs.wechatopen.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.wechatopen.service.WechatOpenApiClient;
import org.dromara.fawrs.wechatopen.service.WXBizMsgCrypt;
import org.dromara.fawrs.wechatopen.service.WechatOpenService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import java.io.StringReader;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 微信第三方平台事件接收（component_verify_ticket/授权通知；免登录）
 * mock provider：明文 JSON；wechat provider：加密 XML（msg_signature/timestamp/nonce 验签 + AES 解密）
 * 授权回跳落地页（landing）：auth_code 换授权方 token 绑定租户
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/fawrs/wechatopen")
public class WechatOpenNotifyController {

    private final WechatOpenService wechatOpenService;
    private final WechatOpenApiClient apiClient;
    private final org.dromara.fawrs.wechatopen.service.ReleaseService releaseService;
    private final IntegrationProperties properties;
    private final ObjectMapper objectMapper;

    /**
     * 授权事件/消息事件推送。微信要求应答字面量 "success"
     * 平台级事件走 /notify；授权方消息事件走 /notify/{authorizerAppid}
     */
    @PostMapping({"/notify", "/notify/{authorizerAppid}"})
    public String notify(@RequestBody String rawBody,
                         @org.springframework.web.bind.annotation.PathVariable(required = false) String authorizerAppid,
                         @RequestParam(required = false, name = "msg_signature") String msgSignature,
                         @RequestParam(required = false) String timestamp,
                         @RequestParam(required = false) String nonce) throws Exception {
        if (!"wechat".equals(properties.getMp().getProvider())) {
            if (!"mock".equals(properties.getMp().getProvider())) {
                throw new ServiceException("微信第三方平台通道已关闭", 501);
            }
            if (!properties.isWechatMockAllowed()) {
                throw new ServiceException("第三方平台模拟事件通道已禁用，请配置真实微信凭证", 501);
            }
        }
        Map<String, String> body;
        if ("wechat".equals(properties.getMp().getProvider())) {
            if (StringUtils.isBlank(msgSignature) || StringUtils.isBlank(timestamp) || StringUtils.isBlank(nonce)) {
                throw new ServiceException("缺少验签参数（msg_signature/timestamp/nonce）");
            }
            try {
                String plainXml = apiClient.msgCrypt().decryptMsg(msgSignature, timestamp, nonce, rawBody);
                body = xmlToMap(plainXml);
            } catch (WXBizMsgCrypt.WXBizMsgCryptException e) {
                throw new ServiceException(e.getMessage());
            }
        } else {
            body = objectMapper.readValue(rawBody, new TypeReference<>() {});
        }
        String eventType = StringUtils.blankToDefault(body.get("InfoType"), body.get("Event"));
        if ("weapp_audit_success".equals(eventType) || "weapp_audit_fail".equals(eventType)) {
            // 小程序审核结果事件（成功/驳回；按 appid 定位租户 auditing 单驱动状态机）
            String eventAppid = StringUtils.blankToDefault(authorizerAppid,
                StringUtils.blankToDefault(body.get("appid"), body.get("AuthorizerAppid")));
            String reason = StringUtils.blankToDefault(body.get("Reason"), body.get("reason"));
            releaseService.handleAuditEvent(eventAppid, "weapp_audit_success".equals(eventType), reason);
            return "success";
        }
        return wechatOpenService.receiveComponentMessage(body);
    }

    /**
     * 授权回跳落地页（免登录）：微信授权完成后浏览器回跳 ?auth_code=xxx&expires_in=600&tenantId=xxx
     * 服务端用 auth_code 换授权方 token 完成绑定，返回结果页
     */
    @GetMapping(value = "/landing", produces = "text/html;charset=UTF-8")
    public String landing(@RequestParam(required = false, name = "auth_code") String authCode,
                          @RequestParam(required = false) String tenantId) {
        String title;
        String detail;
        try {
            wechatOpenService.bindByAuthCode(tenantId, authCode);
            title = "授权成功";
            detail = "小程序已授权托管，可关闭本页。";
        } catch (Exception e) {
            title = "授权失败";
            detail = e.getMessage();
        }
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
            + "<title>" + title + "</title></head><body style=\"font-family:sans-serif;text-align:center;padding-top:80px\">"
            + "<h2>" + title + "</h2><p style=\"color:#666\">" + detail + "</p></body></html>";
    }

    /**
     * 明文 XML → 平铺 Map（禁 DOCTYPE 防 XXE；仅取一级子元素文本）
     */
    static Map<String, String> xmlToMap(String xml) throws Exception {
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        dbf.setExpandEntityReferences(false);
        DocumentBuilder db = dbf.newDocumentBuilder();
        Document doc = db.parse(new InputSource(new StringReader(xml)));
        Element root = doc.getDocumentElement();
        Map<String, String> map = new LinkedHashMap<>();
        NodeList children = root.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node.getNodeType() == Node.ELEMENT_NODE) {
                map.put(node.getNodeName(), node.getTextContent());
            }
        }
        return map;
    }
}
