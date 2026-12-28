package org.dromara.fawrs.qrcode;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.domain.QrcodeLocationRecord;
import org.dromara.fawrs.qrcode.domain.QrcodeScanLog;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.dto.QrcodeLocationReportBody;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeLocationRecordMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeScanLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper;
import org.dromara.fawrs.qrcode.service.QrcodeClaimTicketService;
import org.dromara.fawrs.qrcode.service.QrcodeLocationRateLimiter;
import org.dromara.fawrs.qrcode.service.QrcodeLocationService;
import org.dromara.fawrs.qrcode.service.QrcodeSignService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class QrcodeLocationServiceTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, QrcodeLocationRecord.class);
        TableInfoHelper.initTableInfo(assistant, QrcodeUniqueCode.class);
        TableInfoHelper.initTableInfo(assistant, QrcodeWeworkBind.class);
        TableInfoHelper.initTableInfo(assistant, QrcodeScanLog.class);
    }

    @Mock private QrcodeUniqueCodeMapper codeMapper;
    @Mock private QrcodeActivityMapper activityMapper;
    @Mock private QrcodeClaimTicketService ticketService;
    @Mock private QrcodeWeworkBindMapper bindMapper;
    @Mock private QrcodeScanLogMapper scanLogMapper;
    @Mock private QrcodeLocationRecordMapper locationMapper;
    @Mock private QrcodeSignService signService;
    @Mock private QrcodeLocationRateLimiter rateLimiter;
    @InjectMocks private QrcodeLocationService locationService;

    private QrcodeUniqueCode code;
    private QrcodeActivity activity;
    private QrcodeWeworkBind bind;
    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        now = LocalDateTime.of(2026, 12, 29, 12, 0);
        code = new QrcodeUniqueCode();
        code.setId(901L);
        code.setTenantId("100001");
        code.setActivityId(801L);
        code.setCurrentCycleId(701L);
        activity = new QrcodeActivity();
        activity.setId(801L);
        activity.setLocationPolicy(QrcodeActivity.LOCATION_BEST_EFFORT);
        bind = new QrcodeWeworkBind();
        bind.setId(601L);
        bind.setCustomerId(501L);
        lenient().when(codeMapper.selectOne(any())).thenReturn(code);
        lenient().when(activityMapper.selectById(801L)).thenReturn(activity);
        lenient().when(signService.verify(eq("100001"), eq("trace-1"), eq(801L), eq("sign-1"))).thenReturn(true);
    }

    @Test
    void authorizedReportDerivesRelationsAndRoundsCoordinates() {
        when(bindMapper.selectOne(any())).thenReturn(bind);
        QrcodeScanLog scan = new QrcodeScanLog();
        scan.setId(401L);
        when(scanLogMapper.selectOne(any())).thenReturn(scan);

        locationService.report(body("AUTHORIZED", new BigDecimal("30.123456"),
            new BigDecimal("120.654321"), 25, null), "203.0.113.9", "MicroMessenger");

        ArgumentCaptor<QrcodeLocationRecord> captor = ArgumentCaptor.forClass(QrcodeLocationRecord.class);
        verify(locationMapper).insert(captor.capture());
        QrcodeLocationRecord row = captor.getValue();
        assertEquals("100001", row.getTenantId());
        assertEquals(901L, row.getCodeId());
        assertEquals(701L, row.getCycleId());
        assertEquals(801L, row.getActivityId());
        assertEquals(601L, row.getBindId());
        assertEquals(501L, row.getCustomerId());
        assertEquals(401L, row.getScanLogId());
        assertEquals(QrcodeLocationRecord.STATUS_AUTHORIZED, row.getStatus());
        assertEquals(new BigDecimal("30.123"), row.getLatitude());
        assertEquals(new BigDecimal("120.654"), row.getLongitude());
        assertEquals(25, row.getAccuracyM());
        assertEquals("203.0.113.9", row.getIp());
        assertEquals("MicroMessenger", row.getUserAgent());
        verify(rateLimiter).check(901L, "203.0.113.9");
    }

    @Test
    void deniedReportDoesNotStoreCoordinates() {
        when(bindMapper.selectOne(any())).thenReturn(bind);

        locationService.report(body("DENIED", null, null, null, "user denied"),
            "203.0.113.9", "MicroMessenger");

        ArgumentCaptor<QrcodeLocationRecord> captor = ArgumentCaptor.forClass(QrcodeLocationRecord.class);
        verify(locationMapper).insert(captor.capture());
        assertEquals(QrcodeLocationRecord.STATUS_DENIED, captor.getValue().getStatus());
        assertNull(captor.getValue().getLatitude());
        assertNull(captor.getValue().getLongitude());
        assertEquals("user denied", captor.getValue().getFailReason());
    }

    @Test
    void invalidSignatureIsRejectedWithoutRateLimitOrInsert() {
        when(signService.verify(anyString(), anyString(), anyLong(), anyString())).thenReturn(false);

        assertThrows(ServiceException.class, () -> locationService.report(
            body("DENIED", null, null, null, null), "203.0.113.9", "ua"));

        verify(rateLimiter, never()).check(anyLong(), anyString());
        verify(locationMapper, never()).insert(any(QrcodeLocationRecord.class));
    }

    @Test
    void disabledPolicyDoesNotCollectLocation() {
        activity.setLocationPolicy(QrcodeActivity.LOCATION_DISABLED);

        assertThrows(ServiceException.class, () -> locationService.report(
            body("AUTHORIZED", new BigDecimal("30.1"), new BigDecimal("120.2"), 20, null),
            "203.0.113.9", "ua"));

        verify(locationMapper, never()).insert(any(QrcodeLocationRecord.class));
    }

    @Test
    void invalidLatitudeIsRejected() {
        assertThrows(ServiceException.class, () -> locationService.report(
            body("AUTHORIZED", new BigDecimal("91.0"), new BigDecimal("120.2"), 20, null),
            "203.0.113.9", "ua"));
        verify(locationMapper, never()).insert(any(QrcodeLocationRecord.class));
    }

    @Test
    void requiredReportWithoutSignedClaimTicketIsRejected() {
        activity.setLocationPolicy(QrcodeActivity.LOCATION_REQUIRED);

        assertThrows(ServiceException.class, () -> locationService.report(
            body("AUTHORIZED", new BigDecimal("30.1"), new BigDecimal("120.2"), 20, null),
            "203.0.113.9", "ua"));

        verify(locationMapper, never()).insert(any(QrcodeLocationRecord.class));
    }

    @Test
    void requiredPolicyRequiresRecentSuccessForSameCycleAndBind() {
        activity.setLocationPolicy(QrcodeActivity.LOCATION_REQUIRED);
        QrcodeCodeCycle cycle = new QrcodeCodeCycle();
        cycle.setId(701L);
        when(locationMapper.selectLatestAuthorized(eq("100001"), eq(901L), eq(701L), eq(601L), any()))
            .thenReturn(null);

        assertThrows(ServiceException.class, () -> locationService.assertClaimAllowed(
            activity, code, cycle, 601L, now));

        when(locationMapper.selectLatestAuthorized(eq("100001"), eq(901L), eq(701L), eq(601L), any()))
            .thenReturn(new QrcodeLocationRecord());
        assertDoesNotThrow(() -> locationService.assertClaimAllowed(
            activity, code, cycle, 601L, now));
    }

    @Test
    void bestEffortAndDisabledPoliciesDoNotBlockWithoutSuccess() {
        QrcodeCodeCycle cycle = new QrcodeCodeCycle();
        cycle.setId(701L);
        activity.setLocationPolicy(QrcodeActivity.LOCATION_BEST_EFFORT);

        assertDoesNotThrow(() -> locationService.assertClaimAllowed(activity, code, cycle, 601L, now));
        activity.setLocationPolicy(QrcodeActivity.LOCATION_DISABLED);
        assertDoesNotThrow(() -> locationService.assertClaimAllowed(activity, code, cycle, 601L, now));
        verify(locationMapper, never()).selectLatestAuthorized(any(), any(), any(), any(), any());
    }

    private QrcodeLocationReportBody body(String status, BigDecimal latitude, BigDecimal longitude,
                                          Integer accuracy, String reason) {
        return new QrcodeLocationReportBody("trace-1", "sign-1", null, "external-1",
            status, latitude, longitude, accuracy, reason);
    }
}
