package org.dromara.fawrs.qrcode.wxpay;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Signature;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class WxPayV3ClientTest {

    private HttpServer server;
    private PrivateKey privateKey;
    private WxPayV3Client client;
    private WxPayV3Credentials credentials;

    @BeforeEach
    void setUp() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();
        privateKey = keyPair.getPrivate();
        credentials = new WxPayV3Credentials("1900000000", "CERT-SERIAL",
            privateKeyPem(keyPair.getPrivate()), "0123456789abcdef0123456789abcdef",
            "PUB-KEY-ID", publicKeyPem(keyPair.getPublic()));

        IntegrationProperties properties = new IntegrationProperties();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        properties.getQrcode().setPayApiBase("http://127.0.0.1:" + server.getAddress().getPort());
        client = new WxPayV3Client(properties, new WxPayV3Signer());
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void postSignsRequestAndVerifiesResponse() throws Exception {
        AtomicReference<String> authorization = new AtomicReference<>();
        AtomicReference<String> requestBody = new AtomicReference<>();
        server.createContext("/v3/test", exchange -> {
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            respondSigned(exchange, 200, "{\"result\":\"ok\"}");
        });
        server.start();

        var response = client.post(credentials, "/v3/test", Map.of("amount", 100));

        assertEquals("ok", response.getStr("result"));
        assertTrue(authorization.get().contains("mchid=\"1900000000\""));
        assertTrue(authorization.get().contains("serial_no=\"CERT-SERIAL\""));
        assertEquals("{\"amount\":100}", requestBody.get());
    }

    @Test
    void non2xxErrorKeepsWechatCodeWithoutSecrets() throws Exception {
        server.createContext("/v3/test", exchange -> respond(exchange, 400,
            "{\"code\":\"PARAM_ERROR\",\"message\":\"invalid amount\"}"));
        server.start();

        WxPayV3Exception error = assertThrows(WxPayV3Exception.class,
            () -> client.post(credentials, "/v3/test", Map.of("amount", 100)));

        assertEquals("PARAM_ERROR", error.getCode());
        assertEquals(400, error.getHttpStatus());
        assertFalse(error.getMessage().contains(credentials.merchantPrivateKeyPem()));
        assertFalse(error.getMessage().contains(credentials.apiV3Key()));
    }

    private void respondSigned(HttpExchange exchange, int status, String body) throws IOException {
        String timestamp = Long.toString(System.currentTimeMillis() / 1000);
        String nonce = "response-nonce";
        String signature;
        try {
            signature = signResponse(timestamp, nonce, body);
        } catch (Exception e) {
            throw new IOException(e);
        }
        exchange.getResponseHeaders().add("Wechatpay-Timestamp", timestamp);
        exchange.getResponseHeaders().add("Wechatpay-Nonce", nonce);
        exchange.getResponseHeaders().add("Wechatpay-Signature", signature);
        exchange.getResponseHeaders().add("Wechatpay-Serial", "PUB-KEY-ID");
        respond(exchange, status, body);
    }

    private String signResponse(String timestamp, String nonce, String body) throws Exception {
        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(privateKey);
        signer.update((timestamp + "\n" + nonce + "\n" + body + "\n").getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(signer.sign());
    }

    private void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static String privateKeyPem(PrivateKey key) {
        return pem("PRIVATE KEY", key.getEncoded());
    }

    private static String publicKeyPem(java.security.PublicKey key) {
        return pem("PUBLIC KEY", key.getEncoded());
    }

    private static String pem(String type, byte[] encoded) {
        return "-----BEGIN " + type + "-----\n"
            + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8)).encodeToString(encoded)
            + "\n-----END " + type + "-----";
    }
}
