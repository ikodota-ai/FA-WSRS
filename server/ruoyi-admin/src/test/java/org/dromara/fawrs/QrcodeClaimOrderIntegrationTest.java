package org.dromara.fawrs;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.redis.utils.RedisUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.billing.domain.FawrsPlatformConfig;
import org.dromara.fawrs.billing.mapper.FawrsPlatformConfigMapper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimTicket;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimLog;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodePrize;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.domain.QrcodeTransferAuth;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.dto.WeworkConfigBody;
import org.dromara.fawrs.qrcode.gateway.RedpackCommand;
import org.dromara.fawrs.qrcode.gateway.RedpackResult;
import org.dromara.fawrs.qrcode.gateway.RedpackService;
import org.dromara.fawrs.qrcode.gateway.RedpackStatus;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodePrizeMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper;
import org.dromara.fawrs.qrcode.mapper.TenantWeworkConfigMapper;
import org.dromara.fawrs.qrcode.service.LandingModel;
import org.dromara.fawrs.qrcode.service.QrcodeActivityService;
import org.dromara.fawrs.qrcode.service.QrcodeClaimTicketService;
import org.dromara.fawrs.qrcode.service.QrcodeClaimOrderService;
import org.dromara.fawrs.qrcode.service.QrcodePaymentService;
import org.dromara.fawrs.qrcode.service.QrcodePrizeService;
import org.dromara.fawrs.qrcode.service.QrcodeReportService;
import org.dromara.fawrs.qrcode.service.QrcodeSignService;
import org.dromara.fawrs.qrcode.service.QrcodeStaffWecomService;
import org.dromara.fawrs.qrcode.service.QrcodeTransferAuthService;
import org.dromara.fawrs.qrcode.service.StaffCheckResult;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.qrcode.service.WeworkApiClient;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.domain.SaleOrderQrcode;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderQrcodeMapper;
import org.dromara.fawrs.sales.service.SaleReturnAssembler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-qrreport-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-qrreport-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class QrcodeClaimOrderIntegrationTest {

    private static final String TENANT_A = "100001";
    private static final long ACTIVITY_ID = 900001L;
    private static final long MERCHANT_ID = 900001L;
    private static final String UID = "wm-order-user-01";

    @Autowired
    private QrcodeActivityMapper activityMapper;
    @Autowired
    private QrcodeUniqueCodeMapper codeMapper;
    @Autowired
    private QrcodeWeworkBindMapper bindMapper;
    @Autowired
    private QrcodePaymentOrderMapper paymentOrderMapper;
    @Autowired
    private QrcodePrizeMapper prizeMapper;
    @Autowired
    private QrcodePrizeService prizeService;
    @Autowired
    private TenantWeworkConfigMapper configMapper;
    @Autowired
    private QrcodeClaimTicketService ticketService;
    @Autowired
    private QrcodeClaimOrderService orderService;
    @Autowired
    private QrcodePaymentService paymentService;
    @Autowired
    private QrcodeTransferAuthService transferAuthService;
    @Autowired
    private QrcodeActivityService activityService;
    @Autowired
    private QrcodeReportService reportService;
    @Autowired
    private QrcodeSignService signService;
    @Autowired
    private TenantWeworkConfigService weworkConfigService;
    @Autowired
    private SaleOrderMapper saleOrderMapper;
    @Autowired
    private SaleOrderQrcodeMapper saleOrderQrcodeMapper;
    @Autowired
    private FawrsPlatformConfigMapper platformConfigMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private RedpackService redpackService;
    @MockitoBean
    private WeworkApiClient weworkApiClient;
    @MockitoBean
    private QrcodeStaffWecomService staffWecomService;

    @BeforeEach
    void cleanClaimLocks() {
        lenient().when(staffWecomService.check(any(), any(), any())).thenReturn(
            new StaffCheckResult(true, "DISABLED", null, null));
        deleteClaimLocks();
    }

    @AfterEach
    void clearClaimLocks() {
        deleteClaimLocks();
    }

    @Test
    void concurrentClaimsOnSameCodeCreateOnlyOnePaymentOrder() throws Exception {
        seedActivity(0L, 1, null);
        CodeFixture fixture = seedReportedCode("SYORDER0001", UID);
        String token = ticketService.issue(fixture.bindId(), fixture.codeId()).token();
        when(redpackService.send(any())).thenReturn(success());

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<LandingModel> first = pool.submit(() -> {
                start.await();
                return paymentService.claimByTicket(token, "127.0.0.1", "test");
            });
            Future<LandingModel> second = pool.submit(() -> {
                start.await();
                return paymentService.claimByTicket(token, "127.0.0.1", "test");
            });
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertEquals(1, paymentOrders(fixture.codeId()).size());
        assertEquals(1, paymentOrders(fixture.codeId()).stream()
            .filter(order -> QrcodePaymentOrder.STATUS_SUCCESS.equals(order.getStatus())).count());
        assertEquals(QrcodeUniqueCode.STATUS_CLAIMED, code(fixture.codeId()).getStatus());
        assertEquals(100L, activity().getBudgetUsedFen());
    }

    @Test
    void unknownResultKeepsBudgetAndLockAndQuerySuccessFinishesOrder() {
        seedActivity(0L, 1, null);
        CodeFixture fixture = seedReportedCode("SYORDER0002", UID);
        String token = ticketService.issue(fixture.bindId(), fixture.codeId()).token();
        when(redpackService.send(any())).thenReturn(unknown("SYSTEMERROR", "系统繁忙"));
        when(redpackService.query(any())).thenReturn(unknown("PROCESSING", "发放中"));

        LandingModel first = paymentService.claimByTicket(token, null, null);
        assertTrue(first.title().contains("处理中"), first.title());
        QrcodePaymentOrder order = paymentOrders(fixture.codeId()).get(0);
        Long orderId = order.getId();

        QrcodeUniqueCode afterUnknown = code(fixture.codeId());
        assertEquals(QrcodeUniqueCode.STATUS_REPORTED, afterUnknown.getStatus());
        assertEquals(100L, activity().getBudgetUsedFen());
        assertNotNull(afterUnknown.getClaimInflightNo());

        paymentService.claimByTicket(token, null, null);
        assertEquals(1, paymentOrders(fixture.codeId()).size());
        verify(redpackService, times(1)).send(any());

        when(redpackService.query(any())).thenReturn(success());
        paymentService.syncOrder(orderId);
        assertEquals(QrcodeUniqueCode.STATUS_CLAIMED, code(fixture.codeId()).getStatus());
        assertEquals(QrcodePaymentOrder.STATUS_SUCCESS, paymentOrder(orderId).getStatus());
        assertEquals(100L, activity().getBudgetUsedFen());
    }

    @Test
    void explicitFailureReleasesBudgetAndLockAndAllowsNewOrder() {
        seedActivity(0L, 1, null);
        CodeFixture fixture = seedReportedCode("SYORDER0003", UID);
        String token = ticketService.issue(fixture.bindId(), fixture.codeId()).token();
        when(redpackService.send(any())).thenReturn(failed("BALANCE_NOT_ENOUGH", "余额不足"), success());

        LandingModel failedModel = paymentService.claimByTicket(token, null, null);
        assertTrue(failedModel.title().contains("发放失败"), failedModel.title());
        QrcodePaymentOrder failedOrder = paymentOrders(fixture.codeId()).stream()
            .filter(order -> QrcodePaymentOrder.STATUS_FAILED.equals(order.getStatus())).findFirst().orElseThrow();
        assertEquals("BALANCE_NOT_ENOUGH", failedOrder.getFailCode());
        assertEquals(0L, activity().getBudgetUsedFen());
        assertNull(code(fixture.codeId()).getClaimInflightNo());
        assertNull(code(fixture.codeId()).getClaimBindId());

        LandingModel retried = paymentService.claimByTicket(token, null, null);
        assertTrue(retried.title().contains("领取成功"), retried.title());
        assertEquals(2, paymentOrders(fixture.codeId()).size());
        assertEquals(100L, activity().getBudgetUsedFen());
        assertEquals(QrcodeUniqueCode.STATUS_CLAIMED, code(fixture.codeId()).getStatus());
    }

    @Test
    void insufficientBudgetRejectsBeforeCreatingOrder() {
        seedActivity(50L, 1, null);
        CodeFixture fixture = seedReportedCode("SYORDER0004", UID);
        String token = ticketService.issue(fixture.bindId(), fixture.codeId()).token();

        LandingModel result = paymentService.claimByTicket(token, null, null);
        assertTrue(result.title().contains("已发完"), result.title());
        assertTrue(paymentOrders(fixture.codeId()).isEmpty());
        assertEquals(0L, activity().getBudgetUsedFen());
        assertNull(code(fixture.codeId()).getClaimInflightNo());
    }

    @Test
    void sameCustomerCanClaimMultipleCodes() {
        seedActivity(0L, 1, null);
        CodeFixture first = seedReportedCode("SYORDER0005", UID);
        CodeFixture second = seedReportedCode("SYORDER0006", UID);
        String firstToken = ticketService.issue(first.bindId(), first.codeId()).token();
        String secondToken = ticketService.issue(second.bindId(), second.codeId()).token();
        when(redpackService.send(any())).thenReturn(success());

        assertTrue(paymentService.claimByTicket(firstToken, null, null).title().contains("领取成功"));
        LandingModel secondResult = paymentService.claimByTicket(secondToken, null, null);
        assertTrue(secondResult.title().contains("领取成功"), secondResult.title());
        assertEquals(1, paymentOrders(first.codeId()).size());
        assertEquals(1, paymentOrders(second.codeId()).size());
        assertEquals(QrcodeUniqueCode.STATUS_CLAIMED, code(second.codeId()).getStatus());
    }

    @Test
    void platformMinimumConfigControlsActivityValidation() {
        final String key = "qrcode.claim.min_amount_fen";
        FawrsPlatformConfig original = TenantHelper.ignore(() -> platformConfigMapper.selectById(key));
        try {
            TenantHelper.ignore(() -> {
                FawrsPlatformConfig config = original == null ? new FawrsPlatformConfig() : original;
                config.setConfigKey(key);
                config.setConfigValue("150");
                config.setUpdateTime(LocalDateTime.now());
                if (original == null) {
                    platformConfigMapper.insert(config);
                } else {
                    platformConfigMapper.updateById(config);
                }
            });

            ServiceException error = assertThrows(ServiceException.class,
                () -> activityService.validateRewardRule("{\"type\":\"fixed\",\"amountFen\":100}"));
            assertTrue(error.getMessage().contains("150"), error.getMessage());

            TenantHelper.ignore(() -> platformConfigMapper.deleteById(key));
            activityService.validateRewardRule("{\"type\":\"fixed\",\"amountFen\":100}");
        } finally {
            TenantHelper.ignore(() -> {
                if (original == null) {
                    platformConfigMapper.deleteById(key);
                } else {
                    platformConfigMapper.updateById(original);
                }
            });
        }
    }

    @Test
    void claimedAndUnreportedCodesCannotCreateOrder() {
        seedActivity(0L, 1, null);
        CodeFixture claimed = seedCode("SYORDER0007", UID, QrcodeUniqueCode.STATUS_CLAIMED);
        CodeFixture unreported = seedCode("SYORDER0008", UID, QrcodeUniqueCode.STATUS_UNREPORTED);

        assertThrows(ServiceException.class, () -> orderService.createOrder(
            ticketService.issue(claimed.bindId(), claimed.codeId())));
        assertThrows(ServiceException.class, () -> orderService.createOrder(
            ticketService.issue(unreported.bindId(), unreported.codeId())));
        assertTrue(paymentOrders(claimed.codeId()).isEmpty());
        assertTrue(paymentOrders(unreported.codeId()).isEmpty());
    }

    @Test
    void staffWecomRejectionStopsBeforeOpenidReadyPaymentOrderAndBudget() {
        seedActivity(0L, 1, null);
        CodeFixture fixture = seedReportedCode("SYORDER0030", UID);
        jdbcTemplate.update("update qrcode_unique_code set claim_salesperson_id = 900001 where id = ?",
            fixture.codeId());
        when(redpackService.send(any())).thenReturn(success());
        when(staffWecomService.check(any(), any(), eq(UID))).thenReturn(
            new StaffCheckResult(false, "NOT_FOLLOWING", "请先添加归属员工", null));

        LandingModel result = paymentService.claimByTicket(
            ticketService.issue(fixture.bindId(), fixture.codeId()).token(), null, null);

        assertTrue(result.title().contains("请先添加归属员工"), result.title());
        assertTrue(paymentOrders(fixture.codeId()).isEmpty());
        assertEquals(0L, activity().getBudgetUsedFen());
        verify(redpackService, never()).assertReady(any());
        verify(redpackService, never()).send(any());
        Integer ownerId = jdbcTemplate.queryForObject("select claim_salesperson_id from qrcode_claim_log "
            + "where code_id = ? order by id desc limit 1", Integer.class, fixture.codeId());
        String staffResult = jdbcTemplate.queryForObject("select wecom_staff_result from qrcode_claim_log "
            + "where code_id = ? order by id desc limit 1", String.class, fixture.codeId());
        assertEquals(900001, ownerId);
        assertEquals("NOT_FOLLOWING", staffResult);
    }

    @Test
    void activityNormalizesStaffCheckAndRejectsUnsupportedMallMode() {
        seedActivity(0L, 1, null);
        QrcodeActivity body = TenantHelper.dynamic(TENANT_A, () -> activityService.detail(ACTIVITY_ID));
        body.setMallMode("STRICT");
        ServiceException rejected = assertThrows(ServiceException.class,
            () -> TenantHelper.dynamic(TENANT_A, () -> activityService.edit(ACTIVITY_ID, body)));
        assertTrue(rejected.getMessage().contains("商城"), rejected.getMessage());

        body.setMallMode("OFF");
        body.setWecomStaffCheck("1");
        TenantHelper.dynamic(TENANT_A, () -> activityService.edit(ACTIVITY_ID, body));
        assertEquals("1", activity().getWecomStaffCheck());
        assertEquals("OFF", activity().getMallMode());

        body.setWecomStaffCheck(null);
        body.setMallMode(null);
        TenantHelper.dynamic(TENANT_A, () -> activityService.edit(ACTIVITY_ID, body));
        assertEquals("0", activity().getWecomStaffCheck());
        assertEquals("OFF", activity().getMallMode());
    }

    @Test
    void wecomOpenPlatformAppidCanBeSavedAndReturnedMaskedView() throws Exception {
        WeworkConfigBody body = wxTransferBody("wx-transfer-app", "SCENE-001",
            "0123456789abcdef0123456789abcdef", "private-key-content",
            "cert-serial-001", "public-key-content");
        ObjectMapper strictMapper = objectMapper.copy()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        ObjectNode json = (ObjectNode) strictMapper.readTree(strictMapper.writeValueAsString(body));
        json.put("openPlatformAppid", "wx-open-platform-001");
        WeworkConfigBody withAppid = strictMapper.treeToValue(json, WeworkConfigBody.class);

        weworkConfigService.save(TENANT_A, withAppid);

        assertEquals("wx-open-platform-001",
            weworkConfigService.maskedView(TENANT_A).get("openPlatformAppid"));
    }

    @Test
    void merchantScopeUsesReportedSaleOrderMerchant() {
        seedActivity(0L, 1, "999999");
        CodeFixture fixture = seedReportedCode("SYORDER0009", UID);
        linkSaleOrder(fixture.codeId());
        QrcodeClaimTicket ticket = ticketService.issue(fixture.bindId(), fixture.codeId());

        ServiceException error = assertThrows(ServiceException.class, () -> orderService.createOrder(ticket));
        assertTrue(error.getMessage().contains("商家"), error.getMessage());
        assertTrue(paymentOrders(fixture.codeId()).isEmpty());
    }

    @Test
    void mchBillNoUsesConfiguredMerchantDateAndTenDigitOrderId() {
        seedActivity(0L, 1, null);
        seedWeworkMchId();
        CodeFixture fixture = seedReportedCode("SYORDER0010", UID);
        String token = ticketService.issue(fixture.bindId(), fixture.codeId()).token();
        when(redpackService.send(any())).thenReturn(success());

        paymentService.claimByTicket(token, null, null);
        QrcodePaymentOrder order = paymentOrders(fixture.codeId()).get(0);
        assertNotNull(order.getMchBillNo());
        assertTrue(order.getMchBillNo().matches("1600000001\\d{18}"), order.getMchBillNo());
        assertTrue(order.getMchBillNo().endsWith(String.format("%010d", order.getId())));
    }

    @Test
    void minimumRedpackAmountDefaultsToOneYuan() {
        assertThrows(ServiceException.class,
            () -> activityService.validateRewardRule("{\"type\":\"fixed\",\"amountFen\":50}"));
        assertThrows(ServiceException.class,
            () -> activityService.validateRewardRule("{\"type\":\"random\",\"minFen\":50,\"maxFen\":200}"));
        activityService.validateRewardRule("{\"type\":\"fixed\",\"amountFen\":100}");
    }

    @Test
    void wxTransferDraftCanBeSavedAndCompleteConfigNeverReturnsSecrets() {
        WeworkConfigBody incomplete = wxTransferBody("", "", "", "", "", "");
        weworkConfigService.save(TENANT_A, incomplete);
        var draft = weworkConfigService.maskedView(TENANT_A);
        assertEquals(Boolean.FALSE, draft.get("redpackReady"));
        assertTrue(String.valueOf(draft.get("missingRedpackFields")).contains("transferAppid"));
        assertTrue(String.valueOf(draft.get("missingRedpackFields")).contains("apiV3Key"));
        assertTrue(String.valueOf(draft.get("missingRedpackFields")).contains("merchantPrivateKey"));

        weworkConfigService.save(TENANT_A, wxTransferBody("wx-transfer-app", "SCENE-001",
            "0123456789abcdef0123456789abcdef", "private-key-content",
            "cert-serial-001", "public-key-content"));
        var view = weworkConfigService.maskedView(TENANT_A);
        assertEquals(TenantWeworkConfig.PROVIDER_WX_TRANSFER, view.get("provider"));
        assertEquals(TenantWeworkConfig.TRANSFER_MODE_CONFIRM, view.get("transferMode"));
        assertEquals(Boolean.TRUE, view.get("hasMerchantPrivateKey"));
        assertEquals(Boolean.TRUE, view.get("hasWechatpayPublicKey"));
        assertEquals(Boolean.TRUE, view.get("redpackReady"));
        assertFalse(view.containsKey("merchantPrivateKey"));
        assertFalse(view.containsKey("wechatpayPublicKey"));
        assertFalse(view.containsKey("apiV3Key"));
    }

    @Test
    void wxTransferOrderPersistsChannelMerchantAppAndMode() {
        weworkConfigService.save(TENANT_A, wxTransferBody("wx-transfer-app", "SCENE-001",
            "0123456789abcdef0123456789abcdef", "private-key-content",
            "cert-serial-001", "public-key-content"));
        seedActivity(0L, 1, null);
        CodeFixture fixture = seedReportedCode("SYORDERWX0001", UID);

        QrcodePaymentOrder order = createOrder(fixture);

        assertEquals(QrcodeClaimLog.CHANNEL_WX_TRANSFER, order.getChannel());
        assertEquals(TenantWeworkConfig.TRANSFER_MODE_CONFIRM, order.getTransferMode());
        assertEquals("wx-transfer-app", order.getAppid());
        assertEquals("1900000000", order.getMchId());
        assertNotNull(order.getCustomerId());
    }

    @Test
    void waitUserConfirmReturnsTransferPackageToTicketPage() {
        weworkConfigService.save(TENANT_A, wxTransferBody("wx-transfer-app", "SCENE-001",
            "0123456789abcdef0123456789abcdef", "private-key-content",
            "cert-serial-001", "public-key-content"));
        seedActivity(0L, 1, null);
        CodeFixture fixture = seedReportedCode("SYORDERWX0003", UID);
        when(weworkApiClient.convertToOpenid(any(), eq(UID))).thenReturn("openid-001");
        when(redpackService.send(any())).thenReturn(new RedpackResult(RedpackStatus.PENDING,
            "WX-PENDING-001", null, null, "WAIT_USER_CONFIRM", "package-value", null));
        String token = ticketService.issue(fixture.bindId(), fixture.codeId()).token();

        LandingModel model = paymentService.claimByTicket(token, null, null);

        assertEquals("请确认收款", model.title());
        assertEquals("1900000000", model.transferMchId());
        assertEquals("wx-transfer-app", model.transferAppId());
        assertEquals("package-value", model.transferPackageInfo());
        assertEquals("WAIT_USER_CONFIRM", model.channelStatus());
        assertTrue(model.actionUrl().contains("/claim/ticket?token="));
        QrcodePaymentOrder order = paymentOrders(fixture.codeId()).get(0);
        assertEquals(QrcodePaymentOrder.STATUS_PROCESSING, order.getStatus());
        assertEquals("package-value", order.getPackageInfo());
    }

    @Test
    void wxTransferSingleAmountLimitAppliesToActivityAndOrder() {
        weworkConfigService.save(TENANT_A, wxTransferBody("wx-transfer-app", "SCENE-001",
            "0123456789abcdef0123456789abcdef", "private-key-content",
            "cert-serial-001", "public-key-content", 150));
        seedActivity(0L, 1, null);
        TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeActivity activity = activityMapper.selectById(ACTIVITY_ID);
            activity.setRewardRule("{\"type\":\"fixed\",\"amountFen\":200}");
            activityMapper.updateById(activity);
            return null;
        });

        ServiceException activityError = assertThrows(ServiceException.class,
            () -> TenantHelper.dynamic(TENANT_A, () -> {
                activityService.validateRewardRule("{\"type\":\"fixed\",\"amountFen\":200}");
                return null;
            }));
        assertTrue(activityError.getMessage().contains("150"), activityError.getMessage());

        CodeFixture fixture = seedReportedCode("SYORDERWX0002", UID);
        ServiceException orderError = assertThrows(ServiceException.class,
            () -> createOrder(fixture));
        assertTrue(orderError.getMessage().contains("单笔上限"), orderError.getMessage());
        assertTrue(paymentOrders(fixture.codeId()).isEmpty());
        assertEquals(0L, activity().getBudgetUsedFen());
    }

    @Test
    void transferAuthorizationIsReusedOnlyAfterSuccessfulAuthorization() {
        weworkConfigService.save(TENANT_A, wxTransferBody("wx-transfer-app", "SCENE-001",
            "0123456789abcdef0123456789abcdef", "private-key-content",
            "cert-serial-001", "public-key-content", 20000));
        seedActivity(0L, 1, null);
        CodeFixture fixture = seedReportedCode("SYORDERWXAUTH1", UID);
        QrcodePaymentOrder order = createOrder(fixture);

        QrcodeTransferAuth first = transferAuthService.beginOrReuse(order);
        assertNotNull(first.getOutAuthorizationNo());
        transferAuthService.applyAuthorizationResult(first.getOutAuthorizationNo(),
            new RedpackResult(RedpackStatus.PENDING, null, null, null,
                "WAIT_USER_CONFIRM", "package", null));
        assertTrue(transferAuthService.findValid(TENANT_A, order.getMchId(), order.getAppid(),
            order.getUserHash(), "SCENE-001").isEmpty());

        transferAuthService.applyAuthorizationResult(first.getOutAuthorizationNo(),
            new RedpackResult(RedpackStatus.FAILED, null, "CANCELLED", "用户取消",
                "CANCELLED", null, null));
        assertTrue(transferAuthService.findValid(TENANT_A, order.getMchId(), order.getAppid(),
            order.getUserHash(), "SCENE-001").isEmpty());
        QrcodeTransferAuth second = transferAuthService.beginOrReuse(order);
        assertFalse(first.getId().equals(second.getId()));

        transferAuthService.applyAuthorizationResult(second.getOutAuthorizationNo(),
            new RedpackResult(RedpackStatus.SUCCESS, "WX001", null, null,
                "SUCCESS", null, "AUTH-ID-001"));
        QrcodeTransferAuth reused = transferAuthService.beginOrReuse(order);
        assertEquals(second.getId(), reused.getId());
        assertEquals("AUTH-ID-001", reused.getAuthorizationId());
        assertTrue(transferAuthService.findValid(TENANT_A, order.getMchId(), order.getAppid(),
            order.getUserHash(), "SCENE-001").isPresent());
    }

    @Test
    void autoClaimAttachesAuthorizationAndLaterClaimReusesIt() {
        weworkConfigService.save(TENANT_A, wxTransferBody("wx-transfer-app", "SCENE-001",
            "0123456789abcdef0123456789abcdef", "private-key-content",
            "cert-serial-001", "public-key-content", 20000,
            TenantWeworkConfig.TRANSFER_MODE_AUTO));
        seedActivity(0L, 10, null);
        CodeFixture first = seedReportedCode("SYORDERWXAUTH2", UID);
        CodeFixture second = seedReportedCode("SYORDERWXAUTH3", UID);
        when(weworkApiClient.convertToOpenid(any(), eq(UID))).thenReturn("openid-001");
        when(redpackService.send(any()))
            .thenReturn(new RedpackResult(RedpackStatus.PENDING, "WX-AUTH-PENDING", null, null,
                "WAIT_USER_CONFIRM", "package-value", null))
            .thenReturn(success());

        LandingModel firstModel = paymentService.claimByTicket(
            ticketService.issue(first.bindId(), first.codeId()).token(), null, null);
        assertTrue(firstModel.title().contains("请确认收款"), firstModel.title());
        QrcodePaymentOrder firstOrder = paymentOrders(first.codeId()).get(0);

        ArgumentCaptor<RedpackCommand> captor = ArgumentCaptor.forClass(RedpackCommand.class);
        verify(redpackService).send(captor.capture());
        RedpackCommand firstCommand = captor.getValue();
        assertNotNull(firstCommand.outAuthorizationNo());
        assertFalse(firstCommand.authorizationConfirmed());

        transferAuthService.applyAuthorizationResult(firstCommand.outAuthorizationNo(),
            new RedpackResult(RedpackStatus.SUCCESS, "WX-AUTH-SUCCESS", null, null,
                "SUCCESS", null, "AUTH-ID-002"));
        orderService.markSuccess(firstOrder.getId(), "WX-AUTH-SUCCESS");
        QrcodePaymentOrder finishedFirst = paymentOrders(first.codeId()).get(0);
        assertTrue(transferAuthService.findRelated(finishedFirst).isPresent(),
            "支付单应能关联授权：" + finishedFirst.getAuthorizationId());
        assertTrue(transferAuthService.findValid(TENANT_A, firstOrder.getMchId(), firstOrder.getAppid(),
            firstOrder.getUserHash(), "SCENE-001").isPresent(), "成功授权应可复用");

        LandingModel secondModel = paymentService.claimByTicket(
            ticketService.issue(second.bindId(), second.codeId()).token(), null, null);
        assertTrue(secondModel.title().contains("领取成功"), secondModel.title());
        verify(redpackService, times(2)).send(captor.capture());
        List<RedpackCommand> commands = captor.getAllValues();
        RedpackCommand secondCommand = commands.get(commands.size() - 1);
        assertEquals(firstCommand.outAuthorizationNo(), secondCommand.outAuthorizationNo(),
            "第二笔应复用同一授权单号；confirmed=" + secondCommand.authorizationConfirmed());
        assertTrue(secondCommand.authorizationConfirmed(), "第二笔应走已授权转账");
    }

    @Test
    void inflightClaimBlocksSaleReturnRollback() {
        seedActivity(0L, 1, null);
        CodeFixture fixture = seedReportedCode("SYORDER0011", UID);
        linkSaleOrder(fixture.codeId());
        TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeUniqueCode code = codeMapper.selectById(fixture.codeId());
            code.setClaimInflightNo("MOCK-INFLIGHT-001");
            codeMapper.updateById(code);
        });
        SaleOrderItem item = new SaleOrderItem();
        item.setId(900001L);

        ServiceException error = assertThrows(ServiceException.class, () -> reportService.rollback(
            TENANT_A, "RETURN-INFLIGHT-001",
            List.of(new SaleReturnAssembler.ReturnLine(item, 1))));
        assertTrue(error.getMessage().contains("发放"), error.getMessage());
        QrcodeUniqueCode after = code(fixture.codeId());
        assertEquals(QrcodeUniqueCode.STATUS_REPORTED, after.getStatus());
        assertEquals("MOCK-INFLIGHT-001", after.getClaimInflightNo());
    }

    @Test
    void anotherUserCannotTakeOverExistingInflightOrder() {
        seedActivity(0L, 3, null);
        CodeFixture first = seedReportedCode("SYORDER0012", UID);
        Long otherBindId = seedBind(first.codeId(), "SYORDER0012", "wm-order-user-02");
        String firstToken = ticketService.issue(first.bindId(), first.codeId()).token();
        String otherToken = ticketService.issue(otherBindId, first.codeId()).token();
        when(redpackService.send(any())).thenReturn(unknown("SYSTEMERROR", "系统繁忙"));
        when(redpackService.query(any())).thenReturn(unknown("PROCESSING", "发放中"));

        paymentService.claimByTicket(firstToken, null, null);
        LandingModel other = paymentService.claimByTicket(otherToken, null, null);

        assertTrue(other.title().contains("该奖品正在领取或已被领取"), other.title());
        assertEquals(1, paymentOrders(first.codeId()).size());
        assertEquals(UID, bindOf(paymentOrders(first.codeId()).get(0).getBindId()).getExternalUserid());
    }

    @Test
    void legacyUidClaimIsBlockedInWeworkMode() {
        seedActivity(0L, 1, null);
        CodeFixture fixture = seedReportedCode("SYORDER0013", UID);
        TenantHelper.dynamic(TENANT_A, () -> {
            TenantWeworkConfig config = new TenantWeworkConfig();
            config.setTenantId(TENANT_A);
            config.setProvider(TenantWeworkConfig.PROVIDER_WEWORK);
            config.setCorpId("ww-test-corp");
            config.setCorpSecretEnc("test-corp-secret");
            config.setCreateTime(LocalDateTime.now());
            configMapper.insert(config);
        });

        String sign = TenantHelper.dynamic(TENANT_A,
            () -> signService.sign(TENANT_A, "SYORDER0013", ACTIVITY_ID));
        LandingModel result = paymentService.claimLegacy("SYORDER0013", sign, UID, null, null);

        assertTrue(result.title().contains("欢迎语") || result.title().contains("凭证"), result.title());
        assertTrue(paymentOrders(fixture.codeId()).isEmpty());
    }

    @Test
    void perUserLimitTwoDoesNotDoubleCountSuccessLogAndOrder() {
        seedActivity(0L, 2, null);
        CodeFixture first = seedReportedCode("SYORDER0014", UID);
        CodeFixture second = seedReportedCode("SYORDER0015", UID);
        when(redpackService.send(any())).thenReturn(success());

        LandingModel firstResult = paymentService.claimByTicket(
            ticketService.issue(first.bindId(), first.codeId()).token(), null, null);
        LandingModel secondResult = paymentService.claimByTicket(
            ticketService.issue(second.bindId(), second.codeId()).token(), null, null);

        assertTrue(firstResult.title().contains("领取成功"), firstResult.title());
        assertTrue(secondResult.title().contains("领取成功"), secondResult.title());
        assertEquals(1, paymentOrders(first.codeId()).size());
        assertEquals(1, paymentOrders(second.codeId()).size());
    }

    @Test
    void poolDrawMovesToFallbackAfterNormalStockExhaustedAndStopsWhenFallbackEmpty() {
        seedActivity(0L, 10, null);
        usePoolRule("manual");
        QrcodePrize normal = seedPrize("199元大奖", 19900, 10000, 1, false);
        QrcodePrize fallback = seedPrize("保底奖", 100, 0, 1, true);

        CodeFixture first = seedReportedCode("SYPRIZE0001", UID + "-1");
        QrcodePaymentOrder firstOrder = createOrder(first);
        assertEquals(19900, firstOrder.getAmountFen());
        assertEquals(normal.getId(), firstOrder.getPrizeId());

        CodeFixture second = seedReportedCode("SYPRIZE0002", UID + "-2");
        QrcodePaymentOrder secondOrder = createOrder(second);
        assertEquals(100, secondOrder.getAmountFen());
        assertEquals(fallback.getId(), secondOrder.getPrizeId());

        CodeFixture third = seedReportedCode("SYPRIZE0003", UID + "-3");
        ServiceException error = assertThrows(ServiceException.class, () -> createOrder(third));
        assertTrue(error.getMessage().contains("发完"), error.getMessage());
        assertEquals(1, prize(normal.getId()).getOccupiedQty());
        assertEquals(1, prize(fallback.getId()).getOccupiedQty());
    }

    @Test
    void failedPaymentReleasesPrizeStockAndBudgetForRetry() {
        seedActivity(100000L, 10, null);
        usePoolRule("manual");
        QrcodePrize normal = seedPrize("1元奖", 100, 10000, 1, false);
        seedPrize("保底奖", 100, 0, 5, true);

        CodeFixture first = seedReportedCode("SYPRIZE0011", UID + "-11");
        QrcodePaymentOrder firstOrder = createOrder(first);
        assertEquals(normal.getId(), firstOrder.getPrizeId());
        assertEquals(1, prize(normal.getId()).getOccupiedQty());
        assertEquals(100, activity().getBudgetUsedFen());

        orderService.markFailed(firstOrder.getId(), "TEST_FAIL", "测试明确失败");
        assertEquals(0, prize(normal.getId()).getOccupiedQty());
        assertEquals(0L, activity().getBudgetUsedFen());

        CodeFixture second = seedReportedCode("SYPRIZE0012", UID + "-12");
        QrcodePaymentOrder secondOrder = createOrder(second);
        assertEquals(normal.getId(), secondOrder.getPrizeId());
        assertEquals(1, prize(normal.getId()).getOccupiedQty());
    }

    @Test
    void insufficientBudgetForNormalPrizeFallsBackAndReleasesNormalStock() {
        seedActivity(150L, 10, null);
        usePoolRule("manual");
        QrcodePrize normal = seedPrize("199元大奖", 19900, 10000, 1, false);
        QrcodePrize fallback = seedPrize("保底奖", 100, 0, 2, true);

        CodeFixture fixture = seedReportedCode("SYPRIZE0013", UID + "-13");
        QrcodePaymentOrder order = createOrder(fixture);

        assertEquals(fallback.getId(), order.getPrizeId());
        assertEquals("保底奖", order.getPrizeName());
        assertEquals(100, order.getAmountFen());
        assertEquals(0, prize(normal.getId()).getOccupiedQty());
        assertEquals(1, prize(fallback.getId()).getOccupiedQty());
        assertEquals(100L, activity().getBudgetUsedFen());
    }

    @Test
    void autoFallbackQuantityTracksGeneratedCodeTotal() {
        seedActivity(0L, 10, null);
        usePoolRule("auto");
        QrcodePrize normal = seedPrize("普通奖", 100, 10000, 1, false);
        QrcodePrize fallback = seedPrize("保底奖", 100, 0, 0, true);
        seedReportedCode("SYPRIZE0021", UID + "-21");
        seedReportedCode("SYPRIZE0022", UID + "-22");

        TenantHelper.dynamic(TENANT_A, () -> prizeService.recalculateAutoFallback(ACTIVITY_ID));

        assertEquals(1, prize(fallback.getId()).getTotalQty());
        seedReportedCode("SYPRIZE0023", UID + "-23");
        TenantHelper.dynamic(TENANT_A, () -> prizeService.recalculateAutoFallback(ACTIVITY_ID));
        assertEquals(2, prize(fallback.getId()).getTotalQty());
        assertEquals(1, prize(normal.getId()).getTotalQty());
    }

    @Test
    void prizeCodeCountsExcludeItemOnlyCodes() {
        seedActivity(0L, 10, null);
        usePoolRule("auto");
        seedPrize("普通奖", 100, 10000, 1, false);
        QrcodePrize fallback = seedPrize("保底奖", 100, 0, 0, true);
        seedReportedCode("SYPRIZEITEM0001", UID + "-item");

        TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeUniqueCode itemOnly = new QrcodeUniqueCode();
            itemOnly.setTenantId(TENANT_A);
            itemOnly.setItemCode("ITEM-ONLY-0001");
            itemOnly.setBarcode("690000000001");
            itemOnly.setItemSeqNum(1L);
            itemOnly.setItemSeqLen(4);
            itemOnly.setActivityId(ACTIVITY_ID);
            itemOnly.setBatchId(900001L);
            itemOnly.setStatus(QrcodeUniqueCode.STATUS_REPORTED);
            itemOnly.setCreateTime(LocalDateTime.now());
            itemOnly.setUpdateTime(LocalDateTime.now());
            codeMapper.insert(itemOnly);
            prizeService.recalculateAutoFallback(ACTIVITY_ID);
        });

        QrcodeActivity detail = TenantHelper.dynamic(TENANT_A, () -> activityService.detail(ACTIVITY_ID));
        assertEquals(1L, detail.getCodeTotal(), "仅统计有溯源 URL 的码");
        assertEquals(1L, detail.getReportedTotal(), "单件码状态不计入溯源码上报量");
        assertEquals(0, prize(fallback.getId()).getTotalQty());
    }

    @Test
    void activityCreatePersistsPrizePoolAndDetailReturnsInventory() {
        QrcodeActivity body = new QrcodeActivity();
        body.setName("奖池配置保存测试");
        body.setClaimEnabled("1");
        body.setClaimStartTime(LocalDateTime.now().minusDays(1));
        body.setClaimEndTime(LocalDateTime.now().plusDays(1));
        body.setRewardRule("{\"type\":\"pool\",\"quantityMode\":\"auto\"}");
        body.setPerUserLimit(1);
        body.setBudgetLimitFen(0L);

        QrcodePrize normalInput = new QrcodePrize();
        normalInput.setName("199元大奖");
        normalInput.setAmountType(QrcodePrize.AMOUNT_FIXED);
        normalInput.setAmountFen(19900);
        normalInput.setProbabilityBp(1000);
        normalInput.setTotalQty(2);
        normalInput.setIsFallback(QrcodePrize.FALLBACK_NO);
        normalInput.setStatus(QrcodePrize.STATUS_ENABLED);

        QrcodePrize fallbackInput = new QrcodePrize();
        fallbackInput.setName("保底奖");
        fallbackInput.setAmountType(QrcodePrize.AMOUNT_FIXED);
        fallbackInput.setAmountFen(100);
        fallbackInput.setProbabilityBp(0);
        fallbackInput.setTotalQty(0);
        fallbackInput.setIsFallback(QrcodePrize.FALLBACK_YES);
        fallbackInput.setStatus(QrcodePrize.STATUS_ENABLED);
        body.setPrizes(List.of(normalInput, fallbackInput));

        Long activityId = TenantHelper.dynamic(TENANT_A, () -> activityService.create(body));
        QrcodeActivity detail = TenantHelper.dynamic(TENANT_A, () -> activityService.detail(activityId));

        assertEquals(2, detail.getPrizes().size());
        assertEquals(0L, detail.getCodeTotal());
        assertNotNull(detail.getPrizes().get(0).getId());
        assertEquals(0, detail.getPrizes().get(0).getOccupiedQty());
        assertEquals(1000, detail.getPrizes().get(0).getProbabilityBp());
        assertEquals(QrcodePrize.FALLBACK_YES, detail.getPrizes().get(1).getIsFallback());
    }

    @Test
    void disablingClaimPreservesPrizeConfigurationForReenable() {
        seedActivity(0L, 10, null);
        usePoolRule("manual");
        QrcodePrize normal = seedPrize("普通奖", 100, 10000, 1, false);
        QrcodePrize fallback = seedPrize("保底奖", 100, 0, 5, true);

        QrcodeActivity disableBody = new QrcodeActivity();
        disableBody.setName("关闭领奖保留奖项");
        disableBody.setClaimEnabled("0");
        TenantHelper.dynamic(TENANT_A, () -> activityService.edit(ACTIVITY_ID, disableBody));

        QrcodeActivity disabled = TenantHelper.dynamic(TENANT_A, () -> activityService.detail(ACTIVITY_ID));
        assertNull(disabled.getRewardRule());
        assertEquals(2, disabled.getPrizes().size(), "关闭领奖后仍应返回已配置奖项");

        QrcodeActivity enableBody = new QrcodeActivity();
        enableBody.setName("关闭领奖保留奖项");
        enableBody.setClaimEnabled("1");
        enableBody.setClaimStartTime(LocalDateTime.now().minusDays(1));
        enableBody.setClaimEndTime(LocalDateTime.now().plusDays(1));
        enableBody.setRewardRule("{\"type\":\"pool\",\"quantityMode\":\"auto\"}");
        enableBody.setPerUserLimit(1);
        enableBody.setBudgetLimitFen(0L);
        enableBody.setPrizes(disabled.getPrizes());
        TenantHelper.dynamic(TENANT_A, () -> activityService.edit(ACTIVITY_ID, enableBody));

        QrcodeActivity enabled = TenantHelper.dynamic(TENANT_A, () -> activityService.detail(ACTIVITY_ID));
        assertEquals(2, enabled.getPrizes().size(), "重新开启不应重复创建奖项");
        assertTrue(enabled.getPrizes().stream().anyMatch(item -> normal.getId().equals(item.getId())));
        assertTrue(enabled.getPrizes().stream().anyMatch(item -> fallback.getId().equals(item.getId())));
    }

    @Test
    void weworkOpenidConversionIsEncryptedCachedAndReused() {
        seedActivity(0L, 2, null);
        CodeFixture first = seedReportedCode("SYORDER0016", UID);
        CodeFixture second = seedReportedCode("SYORDER0017", UID);
        seedWeworkProvider();
        when(weworkApiClient.convertToOpenid(any(), org.mockito.ArgumentMatchers.eq(UID)))
            .thenReturn("o-converted-001");
        when(redpackService.send(any())).thenReturn(success());

        LandingModel firstResult = paymentService.claimByTicket(
            ticketService.issue(first.bindId(), first.codeId()).token(), null, null);
        LandingModel secondResult = paymentService.claimByTicket(
            ticketService.issue(second.bindId(), second.codeId()).token(), null, null);

        assertTrue(firstResult.title().contains("领取成功"), firstResult.title());
        assertTrue(secondResult.title().contains("领取成功"), secondResult.title());
        verify(weworkApiClient, times(1)).convertToOpenid(any(), org.mockito.ArgumentMatchers.eq(UID));
        QrcodeWeworkBind stored = bindOf(first.bindId());
        assertNotNull(stored.getOpenidEnc());
        assertFalse(stored.getOpenidEnc().contains("o-converted-001"));
        assertEquals("o-converted-001", weworkConfigService.decryptOpenid(stored.getOpenidEnc()));
    }

    @Test
    void woExternalContactIsRejectedBeforeOrderAndBudgetFreeze() {
        seedActivity(0L, 1, null);
        String woUid = "wo-external-contact-001";
        CodeFixture fixture = seedReportedCode("SYORDER0018", woUid);
        seedWeworkProvider();

        LandingModel result = paymentService.claimByTicket(
            ticketService.issue(fixture.bindId(), fixture.codeId()).token(), null, null);

        assertTrue(result.title().contains("暂不支持"), result.title());
        assertTrue(paymentOrders(fixture.codeId()).isEmpty());
        assertEquals(0L, activity().getBudgetUsedFen());
        assertNotNull(bindOf(fixture.bindId()).getOpenidError());
        verify(weworkApiClient, org.mockito.Mockito.never()).convertToOpenid(any(), any());
    }

    @Test
    void openidConversionTransportFailureDoesNotCreateOrderOrFreezeBudget() {
        seedActivity(0L, 1, null);
        CodeFixture fixture = seedReportedCode("SYORDER0019", UID);
        seedWeworkProvider();
        when(weworkApiClient.convertToOpenid(any(), org.mockito.ArgumentMatchers.eq(UID)))
            .thenThrow(new ServiceException("企微 API 请求失败：timeout"));

        LandingModel result = paymentService.claimByTicket(
            ticketService.issue(fixture.bindId(), fixture.codeId()).token(), null, null);

        assertTrue(result.title().contains("timeout"), result.title());
        assertTrue(paymentOrders(fixture.codeId()).isEmpty());
        assertEquals(0L, activity().getBudgetUsedFen());
    }

    private void seedWeworkProvider() {
        TenantHelper.dynamic(TENANT_A, () -> {
            TenantWeworkConfig config = new TenantWeworkConfig();
            config.setTenantId(TENANT_A);
            config.setProvider(TenantWeworkConfig.PROVIDER_WEWORK);
            config.setCorpId("ww-test-corp");
            config.setCorpSecretEnc("test-corp-secret");
            config.setCreateTime(LocalDateTime.now());
            configMapper.insert(config);
        });
    }

    private WeworkConfigBody wxTransferBody(String appid, String sceneId, String apiV3Key,
                                            String privateKey, String certSerial, String publicKey) {
        return wxTransferBody(appid, sceneId, apiV3Key, privateKey, certSerial, publicKey, 20000);
    }

    private WeworkConfigBody wxTransferBody(String appid, String sceneId, String apiV3Key,
                                            String privateKey, String certSerial, String publicKey,
                                            int singleMaxFen) {
        return wxTransferBody(appid, sceneId, apiV3Key, privateKey, certSerial, publicKey,
            singleMaxFen, TenantWeworkConfig.TRANSFER_MODE_CONFIRM);
    }

    private WeworkConfigBody wxTransferBody(String appid, String sceneId, String apiV3Key,
                                            String privateKey, String certSerial, String publicKey,
                                            int singleMaxFen, String transferMode) {
        return new WeworkConfigBody(TenantWeworkConfig.PROVIDER_WX_TRANSFER, "wx-corp-id",
            "wx-corp-secret", "1900000000", apiV3Key, "contact-config", "https://example.com/qr.png",
            "test", "1000001", "callback-token", null, null, "pay-agent", "pay-secret",
            null, null, transferMode, appid, sceneId, null,
            privateKey, certSerial, publicKey == null || publicKey.isBlank() ? null : "PUB_KEY_ID",
            publicKey, singleMaxFen);
    }

    private void seedActivity(long budgetLimitFen, int perUserLimit, String merchantScope) {
        TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeActivity activity = new QrcodeActivity();
            activity.setId(ACTIVITY_ID);
            activity.setTenantId(TENANT_A);
            activity.setName("订单状态机测试活动");
            activity.setStatus(QrcodeActivity.STATUS_ENABLED);
            activity.setClaimStartTime(LocalDateTime.now().minusDays(1));
            activity.setClaimEndTime(LocalDateTime.now().plusDays(1));
            activity.setRewardRule("{\"type\":\"fixed\",\"amountFen\":100}");
            activity.setPerUserLimit(perUserLimit);
            activity.setBudgetLimitFen(budgetLimitFen);
            activity.setBudgetUsedFen(0L);
            activity.setMerchantScope(merchantScope);
            activity.setCreateTime(LocalDateTime.now());
            activityMapper.insert(activity);
        });
    }

    private void usePoolRule(String quantityMode) {
        TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeActivity activity = activityMapper.selectById(ACTIVITY_ID);
            activity.setRewardRule("{\"type\":\"pool\",\"quantityMode\":\"" + quantityMode + "\"}");
            activityMapper.updateById(activity);
        });
    }

    private QrcodePrize seedPrize(String name, int amountFen, int probabilityBp, int totalQty,
                                 boolean fallback) {
        return TenantHelper.dynamic(TENANT_A, () -> {
            QrcodePrize prize = new QrcodePrize();
            prize.setTenantId(TENANT_A);
            prize.setActivityId(ACTIVITY_ID);
            prize.setName(name);
            prize.setAmountType("fixed");
            prize.setAmountFen(amountFen);
            prize.setProbabilityBp(probabilityBp);
            prize.setTotalQty(totalQty);
            prize.setOccupiedQty(0);
            prize.setIsFallback(fallback ? "1" : "0");
            prize.setStatus("0");
            prize.setSortNo(fallback ? 99 : 1);
            prize.setCreateTime(LocalDateTime.now());
            prize.setUpdateTime(LocalDateTime.now());
            prizeMapper.insert(prize);
            return prize;
        });
    }

    private QrcodePaymentOrder createOrder(CodeFixture fixture) {
        QrcodeClaimTicket ticket = ticketService.issue(fixture.bindId(), fixture.codeId());
        return TenantHelper.dynamic(TENANT_A, () -> orderService.createOrder(ticket));
    }

    private QrcodePrize prize(Long prizeId) {
        return TenantHelper.dynamic(TENANT_A, () -> prizeMapper.selectById(prizeId));
    }

    private CodeFixture seedReportedCode(String uniqueValue, String uid) {
        return seedCode(uniqueValue, uid, QrcodeUniqueCode.STATUS_REPORTED);
    }

    private CodeFixture seedCode(String uniqueValue, String uid, String status) {
        return TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeUniqueCode code = new QrcodeUniqueCode();
            code.setTenantId(TENANT_A);
            code.setUniqueValue(uniqueValue);
            code.setBarcode("690000000001");
            code.setSeqNum(1L);
            code.setSeqLen(6);
            code.setActivityId(ACTIVITY_ID);
            code.setBatchId(900001L);
            code.setStatus(status);
            code.setCreateTime(LocalDateTime.now());
            code.setUpdateTime(LocalDateTime.now());
            codeMapper.insert(code);

            QrcodeWeworkBind bind = new QrcodeWeworkBind();
            bind.setTenantId(TENANT_A);
            bind.setCodeId(code.getId());
            bind.setUniqueValue(uniqueValue);
            bind.setExternalUserid(uid);
            bind.setCreateTime(LocalDateTime.now());
            bindMapper.insert(bind);
            return new CodeFixture(code.getId(), bind.getId());
        });
    }

    private Long seedBind(Long codeId, String uniqueValue, String uid) {
        return TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeWeworkBind bind = new QrcodeWeworkBind();
            bind.setTenantId(TENANT_A);
            bind.setCodeId(codeId);
            bind.setUniqueValue(uniqueValue);
            bind.setExternalUserid(uid);
            bind.setCreateTime(LocalDateTime.now());
            bindMapper.insert(bind);
            return bind.getId();
        });
    }

    private QrcodeWeworkBind bindOf(Long bindId) {
        return TenantHelper.dynamic(TENANT_A, () -> bindMapper.selectById(bindId));
    }

    private void linkSaleOrder(Long codeId) {
        TenantHelper.dynamic(TENANT_A, () -> {
            SaleOrder order = new SaleOrder();
            order.setTenantId(TENANT_A);
            order.setStoreId(900001L);
            order.setMerchantId(MERCHANT_ID);
            order.setOrderNo("ORDER-" + codeId);
            order.setRequestId("REQUEST-" + codeId);
            order.setStatus("submitted");
            order.setSource("scan");
            order.setTotalQty(1);
            order.setReturnedQty(0);
            order.setTotalAmount(new BigDecimal("199.00"));
            order.setBizDate(LocalDate.now());
            order.setCreateTime(LocalDateTime.now());
            saleOrderMapper.insert(order);

            SaleOrderQrcode link = new SaleOrderQrcode();
            link.setTenantId(TENANT_A);
            link.setOrderId(order.getId());
            link.setItemId(900001L);
            link.setCodeId(codeId);
            link.setUniqueValue(code(codeId).getUniqueValue());
            link.setCreateTime(LocalDateTime.now());
            saleOrderQrcodeMapper.insert(link);
        });
    }

    private void seedWeworkMchId() {
        TenantHelper.dynamic(TENANT_A, () -> {
            TenantWeworkConfig config = new TenantWeworkConfig();
            config.setTenantId(TENANT_A);
            config.setProvider(TenantWeworkConfig.PROVIDER_MOCK);
            config.setMchId("1600000001");
            config.setCreateTime(LocalDateTime.now());
            configMapper.insert(config);
        });
    }

    private QrcodeActivity activity() {
        return TenantHelper.dynamic(TENANT_A, () -> activityMapper.selectById(ACTIVITY_ID));
    }

    private QrcodeUniqueCode code(Long codeId) {
        return TenantHelper.dynamic(TENANT_A, () -> codeMapper.selectById(codeId));
    }

    private QrcodePaymentOrder paymentOrder(Long orderId) {
        return TenantHelper.dynamic(TENANT_A, () -> paymentOrderMapper.selectById(orderId));
    }

    private List<QrcodePaymentOrder> paymentOrders(Long codeId) {
        return TenantHelper.dynamic(TENANT_A, () -> paymentOrderMapper.selectList(
            new LambdaQueryWrapper<QrcodePaymentOrder>().eq(QrcodePaymentOrder::getCodeId, codeId)
                .orderByAsc(QrcodePaymentOrder::getId)));
    }

    private void deleteClaimLocks() {
        RedisUtils.getClient().getKeys().deleteByPattern("global:fawrs:qrcode:claim:*");
    }

    private RedpackResult success() {
        return new RedpackResult(RedpackStatus.SUCCESS, "WX" + System.nanoTime(), null, null);
    }

    private RedpackResult unknown(String code, String reason) {
        return new RedpackResult(RedpackStatus.UNKNOWN, null, code, reason);
    }

    private RedpackResult failed(String code, String reason) {
        return new RedpackResult(RedpackStatus.FAILED, null, code, reason);
    }

    private record CodeFixture(Long codeId, Long bindId) {
    }
}
