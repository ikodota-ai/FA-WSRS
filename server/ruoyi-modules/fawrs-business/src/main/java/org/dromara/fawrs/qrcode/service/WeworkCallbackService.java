package org.dromara.fawrs.qrcode.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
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

    /** 欢迎语文案（合规：无诱导分享表述，PRD §18.11） */
    public static final String WELCOME_TEXT =
        "感谢添加！请使用企业微信「扫一扫」再次扫描商品包装上的二维码，验证正品并领取现金奖励。";

    private final TenantWeworkConfigService configService;
    private final WeworkApiClient apiClient;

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
        log.info("[企微回调] 新增外部联系人 tenant={} uid={} state={}", tenantId, externalUserid, state);
        if (StringUtils.isBlank(welcomeCode)) {
            log.warn("[企微回调] 无 welcome_code，跳过欢迎语 tenant={} uid={}", tenantId, externalUserid);
            return;
        }
        try {
            apiClient.sendWelcomeText(config, welcomeCode, WELCOME_TEXT);
        } catch (Exception e) {
            // 欢迎语失败不阻塞回调应答（企微只认 success；失败记日志事后补偿）
            log.warn("[企微回调] 欢迎语发送失败 tenant={} uid={} err={}", tenantId, externalUserid, e.getMessage());
        }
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
