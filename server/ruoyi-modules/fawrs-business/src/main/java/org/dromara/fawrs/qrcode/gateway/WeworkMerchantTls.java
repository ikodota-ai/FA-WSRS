package org.dromara.fawrs.qrcode.gateway;

import org.dromara.common.core.exception.ServiceException;
import org.springframework.stereotype.Component;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import java.io.ByteArrayInputStream;
import java.security.KeyStore;
import java.security.SecureRandom;

@Component
public class WeworkMerchantTls {

    public SSLContext sslContext(byte[] pkcs12, String password) {
        try (ByteArrayInputStream input = new ByteArrayInputStream(pkcs12)) {
            char[] passwordChars = password == null ? new char[0] : password.toCharArray();
            KeyStore keyStore = KeyStore.getInstance("PKCS12");
            keyStore.load(input, passwordChars);
            KeyManagerFactory factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            factory.init(keyStore, passwordChars);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(factory.getKeyManagers(), null, new SecureRandom());
            return context;
        } catch (Exception e) {
            throw new ServiceException("商户支付证书加载失败，请检查 PKCS12 证书和证书密码");
        }
    }
}
