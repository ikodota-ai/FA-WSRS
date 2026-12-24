package org.dromara.fawrs.qrcode.wxpay;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("dev")
class WxPayV3CryptoTest {

    private static final String API_V3_KEY = "12345678901234567890123456789012";
    private static final String ASSOCIATED_DATA = "transfer";
    private static final String NONCE = "123456789012";

    @Test
    void decryptsAesGcmResource() throws Exception {
        String plaintext = "{\"out_bill_no\":\"BILL-1\",\"state\":\"SUCCESS\"}";
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(API_V3_KEY.getBytes(StandardCharsets.UTF_8), "AES"),
            new GCMParameterSpec(128, NONCE.getBytes(StandardCharsets.UTF_8)));
        cipher.updateAAD(ASSOCIATED_DATA.getBytes(StandardCharsets.UTF_8));
        String ciphertext = Base64.getEncoder().encodeToString(cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8)));

        String actual = WxPayV3Crypto.decryptResource(API_V3_KEY, ASSOCIATED_DATA, NONCE, ciphertext);

        assertEquals(plaintext, actual);
    }

    @Test
    void rejectsTamperedCiphertext() throws Exception {
        String plaintext = "{}";
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(API_V3_KEY.getBytes(StandardCharsets.UTF_8), "AES"),
            new GCMParameterSpec(128, NONCE.getBytes(StandardCharsets.UTF_8)));
        cipher.updateAAD(ASSOCIATED_DATA.getBytes(StandardCharsets.UTF_8));
        byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
        encrypted[encrypted.length - 1] ^= 1;
        String tampered = Base64.getEncoder().encodeToString(encrypted);

        assertThrows(IllegalStateException.class,
            () -> WxPayV3Crypto.decryptResource(API_V3_KEY, ASSOCIATED_DATA, NONCE, tampered));
    }
}
