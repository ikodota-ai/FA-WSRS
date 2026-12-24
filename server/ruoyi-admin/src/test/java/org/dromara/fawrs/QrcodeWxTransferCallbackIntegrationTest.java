package org.dromara.fawrs;

import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.dto.WeworkConfigBody;
import org.dromara.fawrs.qrcode.gateway.RedpackResult;
import org.dromara.fawrs.qrcode.gateway.RedpackService;
import org.dromara.fawrs.qrcode.gateway.RedpackStatus;
import org.dromara.fawrs.qrcode.service.QrcodePaymentService;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.qrcode.service.WxTransferCallbackService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-qrreport-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-qrreport-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class QrcodeWxTransferCallbackIntegrationTest {

    private static final String TENANT_A = "100001";
    private static final String BILL_NO = "1900000000202612130000000001";
    private static final String API_V3_KEY = "0123456789abcdef0123456789abcdef";
    private static final String APP_ID = "wx-transfer-app";
    private static final String MCH_ID = "1900000000";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private TenantWeworkConfigService configService;
    @Autowired
    private QrcodePaymentService paymentService;
    @Autowired
    private WxTransferCallbackService callbackService;

    @MockitoBean
    private RedpackService redpackService;

    private PrivateKey privateKey;

    @BeforeEach
    void setUp() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();
        privateKey = keyPair.getPrivate();
        String publicKey = pem("PUBLIC KEY", keyPair.getPublic().getEncoded());
        configService.save(TENANT_A, new WeworkConfigBody(TenantWeworkConfig.PROVIDER_WX_TRANSFER,
            "wx-corp-id", "wx-corp-secret", MCH_ID, API_V3_KEY, "contact-config",
            "https://example.com/qr.png", "test", "1000001", "callback-token", null,
            null, "pay-agent", "pay-secret", null, null,
            TenantWeworkConfig.TRANSFER_MODE_CONFIRM, APP_ID, "SCENE-001", null,
            "private-key-content", "CERT-SERIAL", "PUB_KEY_ID", publicKey, 20000));
        seedPaymentFixture();
    }

    @Test
    void validCallbackIsAnonymousIdempotentAndAdvancesOrderOnce() throws Exception {
        when(redpackService.query(any())).thenReturn(success());
        SignedCallback callback = signedCallback("EVT-SUCCESS-1", 100, APP_ID, MCH_ID, "SUCCESS",
            Instant.now().getEpochSecond());

        perform(callback).andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value("SUCCESS"));
        perform(callback).andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value("SUCCESS"));

        verify(redpackService, times(1)).query(any());
        assertEquals(QrcodePaymentOrder.STATUS_SUCCESS, orderStatus());
        assertEquals("PROCESSED", eventStatus("EVT-SUCCESS-1"));
        assertEquals(1, successClaimLogCount());
    }

    @Test
    void invalidSignatureAndStaleTimestampAreRejected() throws Exception {
        SignedCallback badSignature = signedCallback("EVT-BAD-SIGN", 100, APP_ID, MCH_ID,
            "SUCCESS", Instant.now().getEpochSecond());
        perform(new SignedCallback(badSignature.body(), badSignature.timestamp(),
            badSignature.nonce(), "bad-signature"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("FAIL"));

        SignedCallback stale = signedCallback("EVT-STALE", 100, APP_ID, MCH_ID, "SUCCESS",
            Instant.now().minusSeconds(301).getEpochSecond());
        perform(stale).andExpect(status().isUnauthorized());

        verify(redpackService, never()).query(any());
        assertEquals(0, eventCount());
    }

    @Test
    void amountAndMerchantMismatchAreRejectedBeforeQuery() throws Exception {
        SignedCallback wrongAmount = signedCallback("EVT-AMOUNT", 999, APP_ID, MCH_ID,
            "SUCCESS", Instant.now().getEpochSecond());
        perform(wrongAmount).andExpect(status().isBadRequest());

        SignedCallback wrongApp = signedCallback("EVT-APP", 100, "wx-other-app", MCH_ID,
            "SUCCESS", Instant.now().getEpochSecond());
        perform(wrongApp).andExpect(status().isBadRequest());

        verify(redpackService, never()).query(any());
        assertEquals(0, eventCount());
        assertEquals(QrcodePaymentOrder.STATUS_PROCESSING, orderStatus());
    }

    @Test
    void wrongApiV3KeyIsRejectedBeforeQuery() throws Exception {
        SignedCallback callback = signedCallback("EVT-BAD-AES", BILL_NO,
            "ffffffffffffffffffffffffffffffff", 100, APP_ID, MCH_ID, "SUCCESS",
            Instant.now().getEpochSecond());

        perform(callback).andExpect(status().isBadRequest());

        verify(redpackService, never()).query(any());
        assertEquals(0, eventCount());
        assertEquals(QrcodePaymentOrder.STATUS_PROCESSING, orderStatus());
    }

    @Test
    void unknownOutBillNoIsRejectedBeforeQuery() throws Exception {
        SignedCallback callback = signedCallback("EVT-UNKNOWN-BILL", "UNKNOWN-BILL-001", API_V3_KEY,
            100, APP_ID, MCH_ID, "SUCCESS", Instant.now().getEpochSecond());

        perform(callback).andExpect(status().isBadRequest());

        verify(redpackService, never()).query(any());
        assertEquals(0, eventCount());
        assertEquals(QrcodePaymentOrder.STATUS_PROCESSING, orderStatus());
    }

    @Test
    void callbackAndScheduledQueryConcurrentSuccessLeavesOneClaimLog() throws Exception {
        CountDownLatch queryEntered = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        when(redpackService.query(any())).thenAnswer(invocation -> {
            queryEntered.countDown();
            assertTrue(queryEntered.await(10, TimeUnit.SECONDS), "并发查单未同时进入");
            return success();
        });
        Long orderId = jdbcTemplate.queryForObject(
            "select id from qrcode_payment_order where mch_billno = ?", Long.class, BILL_NO);
        SignedCallback callback = signedCallback("EVT-CONCURRENT-1", 100, APP_ID, MCH_ID, "SUCCESS",
            Instant.now().getEpochSecond());
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<String> callbackResult = executor.submit(() -> {
                start.await();
                return callbackService.handle(TENANT_A, callback.timestamp(), callback.nonce(),
                    callback.signature(), "PUB_KEY_ID", callback.body());
            });
            Future<QrcodePaymentOrder> reconciliationResult = executor.submit(() -> {
                start.await();
                return paymentService.syncOrder(orderId);
            });
            start.countDown();

            assertEquals("SUCCESS", callbackResult.get(20, TimeUnit.SECONDS));
            assertEquals(QrcodePaymentOrder.STATUS_SUCCESS,
                reconciliationResult.get(20, TimeUnit.SECONDS).getStatus());
        } finally {
            executor.shutdownNow();
        }

        verify(redpackService, times(2)).query(any());
        assertEquals(QrcodePaymentOrder.STATUS_SUCCESS, orderStatus());
        assertEquals(1, successClaimLogCount());
        assertEquals("PROCESSED", eventStatus("EVT-CONCURRENT-1"));
    }

    @Test
    void queryFailureLeavesEventReceivedAndSameEventCanRetry() throws Exception {
        when(redpackService.query(any()))
            .thenReturn(new RedpackResult(RedpackStatus.UNKNOWN, null, "QUERY_EXCEPTION", "timeout"))
            .thenReturn(success());
        SignedCallback callback = signedCallback("EVT-RETRY-1", 100, APP_ID, MCH_ID,
            "TRANSFERING", Instant.now().getEpochSecond());

        perform(callback).andExpect(status().isInternalServerError());
        assertEquals("RECEIVED", eventStatus("EVT-RETRY-1"));

        perform(callback).andExpect(status().isOk());
        assertEquals("PROCESSED", eventStatus("EVT-RETRY-1"));
        assertEquals(QrcodePaymentOrder.STATUS_SUCCESS, orderStatus());
        verify(redpackService, times(2)).query(any());
        assertEquals(1, successClaimLogCount());
    }

    private ResultActions perform(SignedCallback callback) throws Exception {
        return mockMvc.perform(post("/fawrs/qrcode/wx-transfer/callback/{tenantId}", TENANT_A)
            .contentType(MediaType.APPLICATION_JSON)
            .header("Wechatpay-Timestamp", callback.timestamp())
            .header("Wechatpay-Nonce", callback.nonce())
            .header("Wechatpay-Signature", callback.signature())
            .header("Wechatpay-Serial", "PUB_KEY_ID")
            .content(callback.body()));
    }

    private SignedCallback signedCallback(String eventId, int amount, String appid, String mchid,
                                          String state, long timestamp) throws Exception {
        return signedCallback(eventId, BILL_NO, API_V3_KEY, amount, appid, mchid, state, timestamp);
    }

    private SignedCallback signedCallback(String eventId, String outBillNo, String apiV3Key,
                                          int amount, String appid, String mchid, String state,
                                          long timestamp) throws Exception {
        String nonce = "callback-nonce";
        String resource = "{\"mchid\":\"" + mchid + "\",\"appid\":\"" + appid
            + "\",\"out_bill_no\":\"" + outBillNo + "\",\"transfer_amount\":" + amount
            + ",\"state\":\"" + state + "\"}";
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(apiV3Key.getBytes(StandardCharsets.UTF_8), "AES"),
            new GCMParameterSpec(128, nonce.getBytes(StandardCharsets.UTF_8)));
        cipher.updateAAD("transfer".getBytes(StandardCharsets.UTF_8));
        String ciphertext = Base64.getEncoder().encodeToString(
            cipher.doFinal(resource.getBytes(StandardCharsets.UTF_8)));
        String body = "{\"id\":\"" + eventId + "\",\"event_type\":\"TRANSFER.FINISHED\","
            + "\"resource\":{\"algorithm\":\"AEAD_AES_256_GCM\",\"associated_data\":\"transfer\","
            + "\"nonce\":\"" + nonce + "\",\"ciphertext\":\"" + ciphertext + "\"}}";
        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(privateKey);
        signer.update((timestamp + "\n" + nonce + "\n" + body + "\n").getBytes(StandardCharsets.UTF_8));
        String signature = Base64.getEncoder().encodeToString(signer.sign());
        return new SignedCallback(body, Long.toString(timestamp), nonce, signature);
    }

    private RedpackResult success() {
        return new RedpackResult(RedpackStatus.SUCCESS, "WX-CALLBACK-001", null, null,
            "SUCCESS", null, null);
    }

    private void seedPaymentFixture() {
        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update("insert into qrcode_activity (id, tenant_id, name, status, claim_start_time, "
            + "claim_end_time, reward_rule, per_user_limit, budget_limit_fen, budget_used_fen, create_time) "
            + "values (900001, ?, '回调测试活动', '1', ?, ?, '{\"type\":\"fixed\",\"amountFen\":100}', "
            + "10, 0, 100, ?)", TENANT_A, now.minusDays(1), now.plusDays(1), now);
        jdbcTemplate.update("insert into qrcode_unique_code (id, tenant_id, unique_value, barcode, seq_num, "
            + "seq_len, activity_id, batch_id, status, claim_inflight_no, create_time, update_time) "
            + "values (910001, ?, 'SY910001', '690000000001', 1, 6, 900001, 900001, '1', ?, ?, ?)",
            TENANT_A, BILL_NO, now, now);
        jdbcTemplate.update("insert into qrcode_wework_bind (id, tenant_id, code_id, unique_value, "
            + "external_userid, external_userid_hash, openid_enc, create_time) "
            + "values (910001, ?, 910001, 'SY910001', 'wm-callback-user', repeat('a', 64), ?, ?)",
            TENANT_A, configService.encryptOpenid("openid-callback"), now);
        jdbcTemplate.update("insert into qrcode_payment_order (tenant_id, code_id, unique_value, activity_id, "
            + "bind_id, user_hash, mch_billno, amount_fen, channel, mch_id, appid, transfer_mode, status, "
            + "query_count, request_time, last_query_time, next_query_time, create_time, update_time) "
            + "values (?, 910001, 'SY910001', 900001, 910001, repeat('b', 64), ?, 100, 'wx_transfer', "
            + "?, ?, 'confirm', 'PROCESSING', 0, ?, ?, ?, ?, ?)",
            TENANT_A, BILL_NO, MCH_ID, APP_ID, now.minusMinutes(10), now.minusMinutes(2),
            now.minusMinutes(1), now, now);
    }

    private String orderStatus() {
        return jdbcTemplate.queryForObject(
            "select status from qrcode_payment_order where mch_billno = ?", String.class, BILL_NO);
    }

    private int eventCount() {
        return jdbcTemplate.queryForObject(
            "select count(*) from qrcode_payment_event where tenant_id = ?", Integer.class, TENANT_A);
    }

    private String eventStatus(String eventId) {
        return jdbcTemplate.queryForObject("select process_status from qrcode_payment_event "
            + "where tenant_id = ? and event_id = ?", String.class, TENANT_A, eventId);
    }

    private int successClaimLogCount() {
        return jdbcTemplate.queryForObject("select count(*) from qrcode_claim_log "
            + "where tenant_id = ? and code_id = 910001 and status = '0'", Integer.class, TENANT_A);
    }

    private static String pem(String type, byte[] encoded) {
        return "-----BEGIN " + type + "-----\n"
            + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8)).encodeToString(encoded)
            + "\n-----END " + type + "-----";
    }

    private record SignedCallback(String body, String timestamp, String nonce, String signature) {
    }
}
