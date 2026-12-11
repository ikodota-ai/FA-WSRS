package org.dromara.fawrs.qrcode.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimTicket;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.wechatopen.service.WXBizMsgCrypt;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.xml.sax.InputSource;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;

/**
 * 企微「联系我」回调（WECHAT-COM-MAPPING.md §1/§3）：
 * GET URL 验证（echostr 解密原样返回）+ POST 事件验签解密（add_external_contact → 欢迎语引导领奖）。
 * 加解密复用 WXBizMsgCrypt（企微密文尾部 receiveid=corpid）；回调 URL 以 tenantId 参数路由租户配置。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WeworkCallbackService {

    private static final String WELCOME_TEXT = "感谢添加企业微信。请点击下方链接完成正品核验并领取现金奖励：\n"
        + "%s\n链接仅用于本次奖励领取，请勿转发给他人。";

    private final TenantWeworkConfigService configService;
    private final WeworkApiClient apiClient;
    private final QrcodeContactWayService contactWayService;
    private final QrcodeClaimTicketService claimTicketService;

    /**
     * GET URL 有效性验证：解密 echostr 原样返回明文
     */
    public String verifyUrl(String tenantId, String msgSignature, String timestamp, String nonce, String echostr) {
        TenantWeworkConfig config = requireMsgReady(tenantId);
        WXBizMsgCrypt crypt = crypt(config);
        String expect = WXBizMsgCrypt.signature(config.getCallbackToken(), timestamp, nonce, echostr);
        if (!expect.equals(msgSignature)) {
            throw new ServiceException("回调签名校验失败");
        }
        return crypt.decrypt(echostr);
    }

    /**
     * POST 事件推送：验签解密 → add_external_contact 发欢迎语；其余事件忽略（返回 success 防重推）
     */
    public void onEvent(String tenantId, String msgSignature, String timestamp, String nonce, String postXml) {
        TenantWeworkConfig config = requireMsgReady(tenantId);
        String plain = crypt(config).decryptMsg(msgSignature, timestamp, nonce, postXml);
        String changeType = xmlValue(plain, "ChangeType");
        if (!"add_external_contact".equals(changeType)) {
            log.debug("[企微回调] 忽略事件 tenant={} changeType={}", tenantId, changeType);
            return;
        }
        String externalUserid = xmlValue(plain, "ExternalUserID");
        String welcomeCode = xmlValue(plain, "WelcomeCode");
        String state = xmlValue(plain, "State");
        log.info("[企微回调] 新增外部联系人 tenant={} uid={}", tenantId, mask(externalUserid));
        if (StringUtils.isBlank(state)) {
            log.warn("[企微回调] state 为空，拒绝绑定 tenant={} uid={}", tenantId, mask(externalUserid));
            return;
        }
        QrcodeContactWayService.BindOutcome outcome = contactWayService.bindByState(tenantId, state, externalUserid);
        if (outcome == null) {
            log.warn("[企微回调] state 无效、过期或不属于当前企业 tenant={}", tenantId);
            return;
        }
        if (!outcome.newlyBound()) {
            log.info("[企微回调] 重复事件已处理，跳过欢迎语 tenant={} bindId={}", tenantId,
                outcome.bind() == null ? null : outcome.bind().getId());
            return;
        }
        if (StringUtils.isBlank(welcomeCode)) {
            log.warn("[企微回调] 无 welcome_code，绑定已完成但跳过欢迎语 tenant={} bindId={}",
                tenantId, outcome.bind().getId());
            return;
        }
        try {
            QrcodeWeworkBind bind = outcome.bind();
            QrcodeClaimTicket ticket = claimTicketService.issue(bind.getId(), bind.getCodeId());
            String ticketUrl = claimTicketService.ticketUrl(ticket.token());
            apiClient.sendWelcomeText(config, welcomeCode, String.format(WELCOME_TEXT, ticketUrl));
        } catch (Exception e) {
            log.warn("[企微回调] 欢迎语发送失败 tenant={} uid={} err={}", tenantId, externalUserid, e.getMessage());
        }
    }

    private String mask(String value) {
        if (StringUtils.isBlank(value) || value.length() <= 6) {
            return "***";
        }
        return value.substring(0, 3) + "***" + value.substring(value.length() - 3);
    }

    private TenantWeworkConfig requireMsgReady(String tenantId) {
        TenantWeworkConfig config = configService.getByTenant(tenantId);
        if (!configService.msgReady(config)) {
            throw new ServiceException("企微回调未配置（corpid/secret/agentid/回调Token/回调AESKey 五要素）", 501);
        }
        return config;
    }

    private WXBizMsgCrypt crypt(TenantWeworkConfig config) {
        // 企微密文尾部 receiveid = corpid（复用公众号算法族，appId 位传 corpid）
        return new WXBizMsgCrypt(config.getCallbackToken(), configService.callbackAesKeyOf(config), config.getCorpId());
    }

    /**
     * 取明文事件 XML 节点值（禁 DOCTYPE 防 XXE）
     */
    public static String xmlValue(String xml, String tag) {
        try {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            dbf.setExpandEntityReferences(false);
            DocumentBuilder db = dbf.newDocumentBuilder();
            Document doc = db.parse(new InputSource(new StringReader(xml)));
            org.w3c.dom.NodeList nodes = doc.getDocumentElement().getElementsByTagName(tag);
            return nodes.getLength() == 0 ? null : nodes.item(0).getTextContent();
        } catch (Exception e) {
            throw new ServiceException("回调事件 XML 解析失败：" + tag);
        }
    }
}
