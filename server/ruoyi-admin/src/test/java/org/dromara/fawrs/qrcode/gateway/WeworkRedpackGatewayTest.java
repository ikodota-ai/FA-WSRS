package org.dromara.fawrs.qrcode.gateway;

import org.dromara.common.core.exception.ServiceException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.net.ssl.SSLContext;
import java.io.ByteArrayOutputStream;
import java.net.SocketTimeoutException;
import java.security.KeyStore;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("dev")
class WeworkRedpackGatewayTest {

    private final WeworkPaySigner signer = new WeworkPaySigner();
    private final WeworkRedpackGateway gateway = new WeworkRedpackGateway(
        null, null, signer, new WeworkMerchantTls());

    @Test
    void paySignUsesSortedNonEmptyParametersAndApiV2Key() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("b", "2");
        params.put("a", "1");
        params.put("empty", "");
        params.put("sign", "IGNORED");
        assertEquals("1F95E313995D1AF940B798647052F7BD",
            signer.signPay(params, "test-key"));
    }

    @Test
    void paySignIncludesWorkwxSignBecauseOfficialRulesRequireIt() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("b", "2");
        params.put("a", "1");
        params.put("workwx_sign", "99BCDAFF065A4B95628E3DB468A874A8");
        assertEquals("7483F8D86651F62E39A5843DE6030346",
            signer.signPay(params, "test-key"));
    }

    @Test
    void workwxSignUsesOfficialSevenFieldsAndApplicationSecret() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("act_name", "XXX");
        params.put("mch_billno", "11111234567890");
        params.put("mch_id", "10000098");
        params.put("nonce_str", "qFKEgfig76DF9912fewmkp");
        params.put("re_openid", "oxTWIuGaIt6gTKsQRLau2M0yL16E");
        params.put("total_amount", "100");
        params.put("wxappid", "wx123456789");
        params.put("remark", "NOT_PART_OF_WORKWX_SIGN");
        assertEquals("8B8D04AFC9FD08094CC5A0C2FA8BB60C",
            signer.signWorkWx(params, "192006250b4c09247ec02edce69f6a2d"));
    }

    @Test
    void classifiesTimeoutAndSystemErrorAsUnknownButBalanceFailureAsFailed() {
        assertSame(RedpackStatus.UNKNOWN,
            gateway.classifyTransportError(new SocketTimeoutException()));
        assertSame(RedpackStatus.UNKNOWN, gateway.classifyReturnCode("FAIL", "SYSTEMERROR"));
        assertSame(RedpackStatus.UNKNOWN, gateway.classifyReturnCode("FAIL", "PROCESSING"));
        assertSame(RedpackStatus.FAILED, gateway.classifyReturnCode("FAIL", "NOTENOUGH"));
        assertSame(RedpackStatus.FAILED, gateway.classifyReturnCode("FAIL", "SIGN_ERROR"));
    }

    @Test
    void loadsPkcs12MerchantCertificate() throws Exception {
        char[] password = "changeit".toCharArray();
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        keyStore.load(null, password);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        keyStore.store(out, password);

        SSLContext context = new WeworkMerchantTls()
            .sslContext(out.toByteArray(), "changeit");
        assertNotNull(context);
        assertThrows(ServiceException.class, () -> new WeworkMerchantTls()
            .sslContext(out.toByteArray(), "wrong-password"));
    }
}
