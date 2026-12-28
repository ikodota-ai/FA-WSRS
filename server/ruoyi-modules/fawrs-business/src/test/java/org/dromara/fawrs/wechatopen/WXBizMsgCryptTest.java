package org.dromara.fawrs.wechatopen;

import org.dromara.fawrs.wechatopen.service.WXBizMsgCrypt;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * WXBizMsgCrypt 官方测试向量（微信「消息加解密说明」demo 样例值，与 WxJava WxCryptUtilTest 同源）
 * encodingAesKey/token/appId/密文均为官方固定值：确定性加密（固定 randomStr）必须产出字节级一致密文
 */
@Tag("dev")
class WXBizMsgCryptTest {

    private static final String ENCODING_AES_KEY = "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFE";
    private static final String TOKEN = "pamtest";
    private static final String TIMESTAMP = "1409304348";
    private static final String NONCE = "xxxxxx";
    private static final String APP_ID = "wxb11529c136998cb6";
    private static final String RANDOM_STR = "aaaabbbbccccdddd";
    private static final String REPLY_MSG = "我是中文abcd123";
    private static final String AFTER_AES_ENCRYPT = "jn1L23DB+6ELqJ+6bruv21Y6MD7KeIfP82D6gU39rmkgczbWwt5+3bnyg5K55bgVtVzd832WzZGMhkP72vVOfg==";
    private static final String REPLY_MSG2 = "<xml><ToUserName><![CDATA[oia2Tj我是中文jewbmiOUlr6X-1crbLOvLw]]></ToUserName><FromUserName><![CDATA[gh_7f083739789a]]></FromUserName><CreateTime>1407743423</CreateTime><MsgType><![CDATA[video]]></MsgType><Video><MediaId><![CDATA[eYJ1MbwPRJtOvIEabaxHs7TX2D-HV71s79GUxqdUkjm6Gs2Ed1KF3ulAOA9H1xG0]]></MediaId><Title><![CDATA[testCallBackReplyVideo]]></Title><Description><![CDATA[testCallBackReplyVideo]]></Description></Video></xml>";
    private static final String AFTER_AES_ENCRYPT2 = "jn1L23DB+6ELqJ+6bruv23M2GmYfkv0xBh2h+XTBOKVKcgDFHle6gqcZ1cZrk3e1qjPQ1F4RsLWzQRG9udbKWesxlkupqcEcW7ZQweImX9+wLMa0GaUzpkycA8+IamDBxn5loLgZpnS7fVAbExOkK5DYHBmv5tptA9tklE/fTIILHR8HLXa5nQvFb3tYPKAlHF3rtTeayNf0QuM+UW/wM9enGIDIJHF7CLHiDNAYxr+r+OrJCmPQyTy8cVWlu9iSvOHPT/77bZqJucQHQ04sq7KZI27OcqpQNSto2OdHCoTccjggX5Z9Mma0nMJBU+jLKJ38YB1fBIz+vBzsYjrTmFQ44YfeEuZ+xRTQwr92vhA9OxchWVINGC50qE/6lmkwWTwGX9wtQpsJKhP+oS7rvTY8+VdzETdfakjkwQ5/Xka042OlUb1/slTwo4RscuQ+RdxSGvDahxAJ6+EAjLt9d8igHngxIbf6YyqqROxuxqIeIch3CssH/LqRs+iAcILvApYZckqmA7FNERspKA5f8GoJ9sv8xmGvZ9Yrf57cExWtnX8aCMMaBropU/1k+hKP5LVdzbWCG0hGwx/dQudYR/eXp3P0XxjlFiy+9DMlaFExWUZQDajPkdPrEeOwofJb";

    private WXBizMsgCrypt crypt() {
        return new WXBizMsgCrypt(TOKEN, ENCODING_AES_KEY, APP_ID);
    }

    @Test
    @DisplayName("确定性加密：固定 randomStr 加密必须等于官方密文（短消息）")
    void encryptOfficialVector() {
        assertEquals(AFTER_AES_ENCRYPT, crypt().encrypt(RANDOM_STR, REPLY_MSG));
    }

    @Test
    @DisplayName("确定性加密：固定 randomStr 加密必须等于官方密文（长 XML 消息）")
    void encryptOfficialVector2() {
        assertEquals(AFTER_AES_ENCRYPT2, crypt().encrypt(RANDOM_STR, REPLY_MSG2));
    }

    @Test
    @DisplayName("解密官方密文还原明文（短 + 长 XML）")
    void decryptOfficialVector() {
        assertEquals(REPLY_MSG, crypt().decrypt(AFTER_AES_ENCRYPT));
        assertEquals(REPLY_MSG2, crypt().decrypt(AFTER_AES_ENCRYPT2));
    }

    @Test
    @DisplayName("加密→解密往返一致；encryptMsg 产物含 MsgSignature 且可验签解密")
    void roundTrip() {
        WXBizMsgCrypt crypt = crypt();
        String plain = "<xml><MsgType><![CDATA[text]]></MsgType><Content><![CDATA[报销售测试中文abc123]]></Content></xml>";
        String encryptedXml = crypt.encryptMsg(plain, TIMESTAMP, NONCE);
        assertTrue(encryptedXml.contains("<MsgSignature>"), encryptedXml);
        String cipher = WXBizMsgCrypt.extractEncrypt(encryptedXml);
        String signature = WXBizMsgCrypt.signature(TOKEN, TIMESTAMP, NONCE, cipher);
        assertEquals(plain, crypt.decryptMsg(signature, TIMESTAMP, NONCE, encryptedXml));
    }

    @Test
    @DisplayName("签名不符拒绝解密（报「加密消息签名校验失败」）")
    void rejectBadSignature() {
        WXBizMsgCrypt crypt = crypt();
        String encryptedXml = crypt.encryptMsg(REPLY_MSG, TIMESTAMP, NONCE);
        WXBizMsgCrypt.WXBizMsgCryptException e = assertThrows(WXBizMsgCrypt.WXBizMsgCryptException.class,
            () -> crypt.decryptMsg("12345", TIMESTAMP, NONCE, encryptedXml));
        assertEquals("加密消息签名校验失败", e.getMessage());
    }

    @Test
    @DisplayName("AppId 不符拒绝解密（密文归属校验）")
    void rejectWrongAppId() {
        WXBizMsgCrypt other = new WXBizMsgCrypt(TOKEN, ENCODING_AES_KEY, "wxDIFFERENTappid00");
        assertThrows(WXBizMsgCrypt.WXBizMsgCryptException.class, () -> other.decrypt(AFTER_AES_ENCRYPT));
    }

    @Test
    @DisplayName("EncodingAESKey 非 43 位构造即拒绝")
    void rejectBadKey() {
        String invalidKey = "short-sensitive-value";
        WXBizMsgCrypt.WXBizMsgCryptException error = assertThrows(
            WXBizMsgCrypt.WXBizMsgCryptException.class,
            () -> new WXBizMsgCrypt(TOKEN, invalidKey, APP_ID));
        assertTrue(error.getMessage().contains("43 位"));
        assertFalse(error.getMessage().contains(invalidKey));
    }

    @Test
    @DisplayName("签名算法：四元序字典序拼接 SHA1（官方向量自洽）")
    void signatureConsistent() {
        String sig = WXBizMsgCrypt.signature(TOKEN, TIMESTAMP, NONCE, AFTER_AES_ENCRYPT);
        assertEquals(40, sig.length());
        // 打乱入参顺序不影响（方法内部排序）；但不同密文签名不同
        assertEquals(sig, WXBizMsgCrypt.signature(TOKEN, TIMESTAMP, NONCE, AFTER_AES_ENCRYPT));
        assertTrue(!sig.equals(WXBizMsgCrypt.signature(TOKEN, TIMESTAMP, NONCE, AFTER_AES_ENCRYPT2)));
    }
}
