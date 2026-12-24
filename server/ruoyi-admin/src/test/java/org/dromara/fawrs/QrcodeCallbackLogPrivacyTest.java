package org.dromara.fawrs;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.dromara.common.core.constant.SystemConstants;
import org.dromara.common.web.interceptor.PlusWebInvokeTimeInterceptor;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class QrcodeCallbackLogPrivacyTest {

    @Test
    void requestLogSanitizerRemovesEncryptedCallbackCiphertext() throws Exception {
        ObjectNode root = new ObjectMapper().createObjectNode();
        ObjectNode resource = root.putObject("resource");
        resource.put("nonce", "public-nonce");
        resource.put("ciphertext", "sensitive-encrypted-resource");
        for (String field : new String[]{"corpSecret", "apiV3Key", "apiV2Key", "paySecret",
            "merchantPrivateKey", "wechatpayPublicKey", "payCertPassword", "callbackAesKey", "openid"}) {
            root.put(field, "sensitive-" + field);
        }

        Method method = PlusWebInvokeTimeInterceptor.class.getDeclaredMethod(
            "removeSensitiveFields", com.fasterxml.jackson.databind.JsonNode.class, String[].class);
        method.setAccessible(true);
        method.invoke(new PlusWebInvokeTimeInterceptor(), root, SystemConstants.EXCLUDE_PROPERTIES);

        assertFalse(root.toString().contains("sensitive-encrypted-resource"));
        for (String field : new String[]{"corpSecret", "apiV3Key", "apiV2Key", "paySecret",
            "merchantPrivateKey", "wechatpayPublicKey", "payCertPassword", "callbackAesKey", "openid"}) {
            assertFalse(root.has(field), "请求日志应移除 " + field);
        }
        assertTrue(root.toString().contains("public-nonce"));
    }
}
