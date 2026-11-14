package org.dromara.fawrs.wechatopen.service;

import org.dromara.common.core.utils.StringUtils;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;

import org.w3c.dom.Document;
import org.xml.sax.InputSource;

/**
 * 微信消息加解密（WXBizMsgCrypt，公众号/第三方平台通用安全模式）
 * 算法：AES-256-CBC（密钥 = Base64Decode(encodingAESKey + "=")，IV = 密钥前 16 字节）+ PKCS7（块长 32）
 * 明文结构：random(16) + msgLen(4 字节网络序) + msg + appId；签名 = SHA1(sort(token,timestamp,nonce,encryptMsg))
 * 与微信官方 demo 行为一致（官方测试向量见 WXBizMsgCryptTest）
 */
public class WXBizMsgCrypt {

    private static final int BLOCK_SIZE = 32;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String RANDOM_CHARS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";

    private final String token;
    private final byte[] aesKey;
    private final String appId;

    public WXBizMsgCrypt(String token, String encodingAesKey, String appId) {
        if (StringUtils.isBlank(encodingAesKey) || encodingAesKey.length() != 43) {
            throw new WXBizMsgCryptException("EncodingAESKey 非法（应为 43 位字符）：" + encodingAesKey);
        }
        this.token = token;
        this.aesKey = Base64.getDecoder().decode(encodingAesKey + "=");
        this.appId = appId;
    }

    /**
     * 加密明文（随机串由调用方给定；测试可固定 randomStr 得到确定性密文）
     */
    public String encrypt(String randomStr, String plainText) {
        byte[] randomBytes = randomStr.getBytes(StandardCharsets.UTF_8);
        byte[] plainBytes = plainText.getBytes(StandardCharsets.UTF_8);
        byte[] lenBytes = numberToNetworkOrder(plainBytes.length);
        byte[] appIdBytes = appId.getBytes(StandardCharsets.UTF_8);

        byte[] raw = concat(randomBytes, lenBytes, plainBytes, appIdBytes);
        raw = concat(raw, pkcs7Pad(raw.length));
        try {
            Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(aesKey, "AES"), new IvParameterSpec(aesKey, 0, 16));
            return Base64.getEncoder().encodeToString(cipher.doFinal(raw));
        } catch (Exception e) {
            throw new WXBizMsgCryptException("加密失败", e);
        }
    }

    /**
     * 加密并包装为可回复微信的密文 XML（含 MsgSignature/TimeStamp/Nonce）
     */
    public String encryptMsg(String replyMsg, String timestamp, String nonce) {
        String encrypt = encrypt(genRandomStr(), replyMsg);
        String signature = signature(token, timestamp, nonce, encrypt);
        return "<xml>"
            + "\n<Encrypt><![CDATA[" + encrypt + "]]></Encrypt>"
            + "\n<MsgSignature><![CDATA[" + signature + "]]></MsgSignature>"
            + "\n<TimeStamp>" + timestamp + "</TimeStamp>"
            + "\n<Nonce><![CDATA[" + nonce + "]]></Nonce>"
            + "\n</xml>";
    }

    /**
     * 解密密文（不验签名；验签用 decryptMsg）
     */
    public String decrypt(String cipherText) {
        byte[] original;
        try {
            Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(aesKey, "AES"), new IvParameterSpec(aesKey, 0, 16));
            original = cipher.doFinal(Base64.getDecoder().decode(cipherText));
        } catch (Exception e) {
            throw new WXBizMsgCryptException("解密失败", e);
        }
        byte[] unpadded = pkcs7Unpad(original);
        // 16 字节随机串 + 4 字节网络序长度 + msg + appId
        if (unpadded.length < 20) {
            throw new WXBizMsgCryptException("解密结果非法（长度过短）");
        }
        int msgLen = networkOrderToNumber(unpadded, 16);
        if (20 + msgLen > unpadded.length) {
            throw new WXBizMsgCryptException("解密结果非法（消息长度越界）");
        }
        String msg = new String(unpadded, 20, msgLen, StandardCharsets.UTF_8);
        String fromAppId = new String(unpadded, 20 + msgLen, unpadded.length - 20 - msgLen, StandardCharsets.UTF_8);
        if (!appId.equals(fromAppId)) {
            throw new WXBizMsgCryptException("AppId 校验失败（密文归属 " + fromAppId + "）");
        }
        return msg;
    }

    /**
     * 验签 + 解密微信推送的密文 XML，返回内部明文 XML
     */
    public String decryptMsg(String msgSignature, String timestamp, String nonce, String postXml) {
        String encrypt = extractEncrypt(postXml);
        String expect = signature(token, timestamp, nonce, encrypt);
        if (!expect.equals(msgSignature)) {
            throw new WXBizMsgCryptException("加密消息签名校验失败");
        }
        return decrypt(encrypt);
    }

    /**
     * 安全签名：SHA1(sort(token, timestamp, nonce, encryptMsg) 拼接) 小写 hex
     */
    public static String signature(String token, String timestamp, String nonce, String encryptMsg) {
        try {
            List<String> parts = new ArrayList<>(List.of(token, timestamp, nonce, encryptMsg));
            Collections.sort(parts);
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest(String.join("", parts).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (Exception e) {
            throw new WXBizMsgCryptException("签名计算失败", e);
        }
    }

    /**
     * 从密文 XML 提取 Encrypt 节点文本（禁 DOCTYPE 防 XXE）
     */
    public static String extractEncrypt(String xml) {
        try {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            dbf.setExpandEntityReferences(false);
            DocumentBuilder db = dbf.newDocumentBuilder();
            Document doc = db.parse(new InputSource(new StringReader(xml)));
            return doc.getDocumentElement().getElementsByTagName("Encrypt").item(0).getTextContent();
        } catch (Exception e) {
            throw new WXBizMsgCryptException("密文 XML 解析失败", e);
        }
    }

    public static String genRandomStr() {
        StringBuilder sb = new StringBuilder(16);
        for (int i = 0; i < 16; i++) {
            sb.append(RANDOM_CHARS.charAt(RANDOM.nextInt(RANDOM_CHARS.length())));
        }
        return sb.toString();
    }

    private static byte[] numberToNetworkOrder(int number) {
        return new byte[]{(byte) (number >> 24 & 0xFF), (byte) (number >> 16 & 0xFF), (byte) (number >> 8 & 0xFF), (byte) (number & 0xFF)};
    }

    private static int networkOrderToNumber(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF) << 24 | (bytes[offset + 1] & 0xFF) << 16 | (bytes[offset + 2] & 0xFF) << 8 | (bytes[offset + 3] & 0xFF);
    }

    private static byte[] pkcs7Pad(int count) {
        int amount = BLOCK_SIZE - (count % BLOCK_SIZE);
        byte pad = (byte) (amount & 0xFF);
        byte[] result = new byte[amount];
        java.util.Arrays.fill(result, pad);
        return result;
    }

    private static byte[] pkcs7Unpad(byte[] padded) {
        int pad = padded[padded.length - 1] & 0xFF;
        if (pad < 1 || pad > BLOCK_SIZE) {
            pad = 0;
        }
        byte[] result = new byte[padded.length - pad];
        System.arraycopy(padded, 0, result, 0, result.length);
        return result;
    }

    private static byte[] concat(byte[]... arrays) {
        int total = 0;
        for (byte[] a : arrays) {
            total += a.length;
        }
        byte[] result = new byte[total];
        int offset = 0;
        for (byte[] a : arrays) {
            System.arraycopy(a, 0, result, offset, a.length);
            offset += a.length;
        }
        return result;
    }

    /**
     * 加解密异常（签名不符/密钥非法/密文损坏/AppId 不符）
     */
    public static class WXBizMsgCryptException extends RuntimeException {
        public WXBizMsgCryptException(String message) {
            super(message);
        }

        public WXBizMsgCryptException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
