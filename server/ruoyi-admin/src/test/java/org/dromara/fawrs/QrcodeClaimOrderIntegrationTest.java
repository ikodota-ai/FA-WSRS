package org.dromara.fawrs;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.redis.utils.RedisUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimTicket;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.gateway.RedpackCommand;
import org.dromara.fawrs.qrcode.gateway.RedpackResult;
import org.dromara.fawrs.qrcode.gateway.RedpackService;
import org.dromara.fawrs.qrcode.gateway.RedpackStatus;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper;
import org.dromara.fawrs.qrcode.mapper.TenantWeworkConfigMapper;
import org.dromara.fawrs.qrcode.service.LandingModel;
import org.dromara.fawrs.qrcode.service.QrcodeActivityService;
import org.dromara.fawrs.qrcode.service.QrcodeClaimTicketService;
import org.dromara.fawrs.qrcode.service.QrcodeClaimOrderService;
import org.dromara.fawrs.qrcode.service.QrcodePaymentService;
import org.dromara.fawrs.qrcode.service.QrcodeReportService;
import org.dromara.fawrs.qrcode.service.QrcodeSignService;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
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
import static org.mockito.Mockito.times;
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
    private TenantWeworkConfigMapper configMapper;
    @Autowired
    private QrcodeClaimTicketService ticketService;
    @Autowired
    private QrcodeClaimOrderService orderService;
    @Autowired
    private QrcodePaymentService paymentService;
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

    @MockitoBean
    private RedpackService redpackService;
    @MockitoBean
    private WeworkApiClient weworkApiClient;

    @BeforeEach
    void cleanClaimLocks() {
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
    void perUserLimitCountsOnlyActiveOrders() {
        seedActivity(0L, 1, null);
        CodeFixture first = seedReportedCode("SYORDER0005", UID);
        CodeFixture second = seedReportedCode("SYORDER0006", UID);
        String firstToken = ticketService.issue(first.bindId(), first.codeId()).token();
        String secondToken = ticketService.issue(second.bindId(), second.codeId()).token();
        when(redpackService.send(any())).thenReturn(success());

        assertTrue(paymentService.claimByTicket(firstToken, null, null).title().contains("领取成功"));
        LandingModel limited = paymentService.claimByTicket(secondToken, null, null);
        assertTrue(limited.title().contains("次数已达上限"), limited.title());
        assertTrue(paymentOrders(second.codeId()).isEmpty());
        assertNull(code(second.codeId()).getClaimInflightNo());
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
            TENANT_A, List.of(new SaleReturnAssembler.ReturnLine(item, 1))));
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
            config.setCreateTime(LocalDateTime.now());
            configMapper.insert(config);
        });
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
