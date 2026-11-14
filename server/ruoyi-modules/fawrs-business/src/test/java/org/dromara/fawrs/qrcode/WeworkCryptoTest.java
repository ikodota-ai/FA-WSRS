package org.dromara.fawrs.qrcode;

import org.dromara.fawrs.wechatopen.service.WXBizMsgCrypt;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 企微回调加解密（复用 WXBizMsgCrypt，appId 位=corpid）
 * 验签/加解密往返/错误 token 拒绝/echostr 明文还原
 */
@Tag("dev")
class WeworkCryptoTest {

    private static final String TOKEN = "weworkCallbackToken01";
    private static final String AES_KEY = "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFG"; // 43 位
    private static final String CORP_ID = "ww1234567890abcdef";

    @Test
    @DisplayName("验签+解密往返：事件 XML 与 echostr 明文还原")
    void roundtrip() {
        WXBizMsgCrypt crypt = new WXBizMsgCrypt(TOKEN, AES_KEY, CORP_ID);
        String timestamp = "1700000000";
        String nonce = "nonce123";

        // 事件消息往返
        String eventXml = "<xml><ToUserName><![CDATA[" + CORP_ID + "]]></ToUserName>"
            + "<ChangeType><![CDATA[add_external_contact]]></ChangeType></xml>";
        String encrypted = crypt.encryptMsg(eventXml, timestamp, nonce);
        String encryptNode = WXBizMsgCrypt.extractEncrypt(encrypted);
        String signature = WXBizMsgCrypt.signature(TOKEN, timestamp, nonce, encryptNode);
        String decrypted = crypt.decryptMsg(signature, timestamp, nonce, encrypted);
        assertEquals(eventXml, decrypted, "事件 XML 解密还原");

        // echostr 还原（URL 验证场景）
        String echo = crypt.encrypt(WXBizMsgCrypt.genRandomStr(), "echo-verify-123");
        assertEquals("echo-verify-123", crypt.decrypt(echo), "echostr 明文还原");
    }

    @Test
    @DisplayName("安全属性：错误 token 验签拒绝；异企业 corpid 解密拒绝")
    void guards() {
        WXBizMsgCrypt crypt = new WXBizMsgCrypt(TOKEN, AES_KEY, CORP_ID);
        String timestamp = "1700000000";
        String nonce = "nonce123";
        String encrypted = crypt.encryptMsg("<xml><x>1</x></xml>", timestamp, nonce);
        String encryptNode = WXBizMsgCrypt.extractEncrypt(encrypted);

        String wrongSign = WXBizMsgCrypt.signature("wrong-token", timestamp, nonce, encryptNode);
        assertNotEquals(WXBizMsgCrypt.signature(TOKEN, timestamp, nonce, encryptNode), wrongSign);
        assertThrows(WXBizMsgCrypt.WXBizMsgCryptException.class,
            () -> crypt.decryptMsg(wrongSign, timestamp, nonce, encrypted), "错误签名应拒绝");

        WXBizMsgCrypt otherCorp = new WXBizMsgCrypt(TOKEN, AES_KEY, "ww0000000000000000");
        assertThrows(WXBizMsgCrypt.WXBizMsgCryptException.class,
            () -> otherCorp.decrypt(encryptNode), "异企业密文应拒绝");
    }

    @Test
    @DisplayName("事件字段解析：xmlValue 取 ChangeType/ExternalUserID/WelcomeCode")
    void eventFieldParse() {
        String plain = "<xml><ToUserName><![CDATA[ww123]]></ToUserName>"
            + "<ChangeType><![CDATA[add_external_contact]]></ChangeType>"
            + "<ExternalUserID><![CDATA[wm-real-001]]></ExternalUserID>"
            + "<State><![CDATA[]]></State>"
            + "<WelcomeCode><![CDATA[wc-abc]]></WelcomeCode></xml>";
        assertEquals("add_external_contact",
            org.dromara.fawrs.qrcode.service.WeworkCallbackService.xmlValue(plain, "ChangeType"));
        assertEquals("wm-real-001",
            org.dromara.fawrs.qrcode.service.WeworkCallbackService.xmlValue(plain, "ExternalUserID"));
        assertEquals("wc-abc",
            org.dromara.fawrs.qrcode.service.WeworkCallbackService.xmlValue(plain, "WelcomeCode"));
        assertTrue(org.dromara.fawrs.qrcode.service.WeworkCallbackService.xmlValue(plain, "State").isEmpty());
    }
}
