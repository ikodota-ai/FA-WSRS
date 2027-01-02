package org.dromara.fawrs.risk;

import jakarta.servlet.http.HttpServletRequest;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.risk.domain.QrcodeRiskAlert;
import org.dromara.fawrs.risk.domain.QrcodeRiskRecipient;
import org.dromara.fawrs.risk.mapper.QrcodeRiskAlertMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskDeliveryMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskRecipientMapper;
import org.dromara.fawrs.risk.service.MobileRiskService;
import org.dromara.fawrs.risk.service.RiskAlertService;
import org.dromara.fawrs.risk.service.RiskQueryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class MobileRiskServiceTest {

    @Mock private RiskQueryService queryService;
    @Mock private RiskAlertService alertService;
    @Mock private QrcodeRiskAlertMapper alertMapper;
    @Mock private QrcodeRiskRecipientMapper recipientMapper;
    @Mock private QrcodeRiskDeliveryMapper deliveryMapper;

    private MobileRiskService service;
    private StoreLoginUser user;

    @BeforeEach
    void setUp() {
        service = new MobileRiskService(queryService, alertService, alertMapper,
            recipientMapper, deliveryMapper);
        user = new StoreLoginUser();
        user.setTenantId("100001");
        user.setUserId(88L);
        user.setIdentity(StoreIdentities.EMPLOYEE);
    }

    @Test
    void assignedRecipientCanReleaseWithoutRiskPermission() {
        QrcodeRiskAlert alert = alert();
        when(queryService.requireAlert(201L, "100001")).thenReturn(alert);
        when(recipientMapper.selectList(any())).thenReturn(List.of(recipient(9L)));
        when(deliveryMapper.selectCount(any())).thenReturn(1L);
        HttpServletRequest request = request("1.2.3.4", "Mobile UA");

        service.release(user, 201L, "现场核实", request, LocalDateTime.now());

        verify(alertService).releaseByAdmin(eq(201L), eq("100001"), eq("现场核实"),
            eq(88L), any(), eq("1.2.3.4"), eq("Mobile UA"), any());
        verify(queryService, never()).checkCanHandle(anyLong(), any());
    }

    @Test
    void unrelatedEmployeeCannotRelease() {
        when(queryService.requireAlert(202L, "100001")).thenReturn(alert());
        when(recipientMapper.selectList(any())).thenReturn(List.of());

        assertThrows(ServiceException.class, () -> service.release(user, 202L, "核实",
            request("1.2.3.4", "UA"), LocalDateTime.now()));
        verify(alertService, never()).releaseByAdmin(anyLong(), any(), any(), anyLong(),
            any(), any(), any(), any());
    }

    @Test
    void crossTenantAlertIsNotFoundBeforeAuthorization() {
        when(queryService.requireAlert(203L, "100001"))
            .thenThrow(new ServiceException("风险预警不存在", 404));

        assertThrows(ServiceException.class, () -> service.release(user, 203L, "核实",
            request("1.2.3.4", "UA"), LocalDateTime.now()));
        verify(recipientMapper, never()).selectList(any());
    }

    private QrcodeRiskAlert alert() {
        QrcodeRiskAlert alert = new QrcodeRiskAlert();
        alert.setId(201L);
        alert.setTenantId("100001");
        alert.setStatus(QrcodeRiskAlert.STATUS_OPEN);
        return alert;
    }

    private QrcodeRiskRecipient recipient(Long id) {
        QrcodeRiskRecipient recipient = new QrcodeRiskRecipient();
        recipient.setId(id);
        recipient.setTenantId("100001");
        recipient.setPrincipalType(NotifyPrincipal.SYS_USER);
        recipient.setPrincipalId(88L);
        recipient.setStatus("0");
        return recipient;
    }

    private HttpServletRequest request(String ip, String ua) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        lenient().when(request.getRemoteAddr()).thenReturn(ip);
        lenient().when(request.getHeader("User-Agent")).thenReturn(ua);
        lenient().when(request.getHeader("X-Forwarded-For")).thenReturn(null);
        return request;
    }
}
