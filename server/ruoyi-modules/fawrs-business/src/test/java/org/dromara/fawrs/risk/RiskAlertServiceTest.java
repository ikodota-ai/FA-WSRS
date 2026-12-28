package org.dromara.fawrs.risk;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.risk.domain.QrcodeRiskAlert;
import org.dromara.fawrs.risk.domain.QrcodeRiskAction;
import org.dromara.fawrs.risk.mapper.QrcodeRiskActionMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskAlertMapper;
import org.dromara.fawrs.risk.service.RiskAlertService;
import org.dromara.fawrs.risk.service.RiskConfigService;
import org.dromara.fawrs.risk.service.RiskTokenService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class RiskAlertServiceTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, QrcodeRiskAlert.class);
    }

    @Mock private QrcodeRiskAlertMapper alertMapper;
    @Mock private QrcodeRiskActionMapper actionMapper;
    @Mock private RiskConfigService configService;

    private final RiskTokenService tokenService = new RiskTokenService();
    private RiskAlertService alertService;
    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        alertService = new RiskAlertService(alertMapper, actionMapper, configService, tokenService);
        now = LocalDateTime.of(2026, 12, 28, 16, 0);
    }

    @Test
    void tokenReleaseRequiresReasonAndMarksAlertReleased() {
        String raw = tokenService.generate();
        QrcodeRiskAlert alert = openAlert(raw, now.plusHours(2));
        when(alertMapper.selectOne(any())).thenReturn(alert);

        alertService.releaseByToken(raw, "  核实为正常顾客  ", "1.2.3.4", "Mobile UA", now);

        assertEquals(QrcodeRiskAlert.STATUS_RELEASED, alert.getStatus());
        assertNull(alert.getOpenKey());
        assertEquals("核实为正常顾客", alert.getReleaseReason());
        assertEquals("LINK", alert.getReleaseSource());
        assertEquals("1.2.3.4", alert.getReleaseIp());
        assertEquals(now, alert.getTokenUsedTime());
        verify(alertMapper).updateById(alert);
        verify(actionMapper).insert(any(QrcodeRiskAction.class));
    }

    @Test
    void expiredTokenCannotRelease() {
        String raw = tokenService.generate();
        QrcodeRiskAlert alert = openAlert(raw, now.minusMinutes(1));
        when(alertMapper.selectOne(any())).thenReturn(alert);

        assertThrows(ServiceException.class, () -> alertService.releaseByToken(
            raw, "核实", "1.2.3.4", "UA", now));
        verify(alertMapper, never()).updateById(any(QrcodeRiskAlert.class));
    }

    @Test
    void blankReasonIsRejectedBeforeTokenLookup() {
        assertThrows(ServiceException.class, () -> alertService.releaseByToken(
            "raw", " ", "1.2.3.4", "UA", now));
        verify(alertMapper, never()).selectOne(any());
    }

    @Test
    void releasePersistsClearedOpenKeySoANewAlertCanOpen() {
        String raw = tokenService.generate();
        QrcodeRiskAlert alert = openAlert(raw, now.plusHours(2));
        when(alertMapper.selectOne(any())).thenReturn(alert);

        alertService.releaseByToken(raw, "核实为正常退货", "1.2.3.4", "UA", now);

        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<Wrapper<QrcodeRiskAlert>> captor =
            org.mockito.ArgumentCaptor.forClass(Wrapper.class);
        verify(alertMapper).update(isNull(), captor.capture());
        assertTrue(captor.getValue().getSqlSet().contains("open_key"));
    }

    private QrcodeRiskAlert openAlert(String raw, LocalDateTime expiry) {
        QrcodeRiskAlert alert = new QrcodeRiskAlert();
        alert.setId(201L);
        alert.setTenantId("100001");
        alert.setType(QrcodeRiskAlert.TYPE_CODE);
        alert.setTargetId(11L);
        alert.setStatus(QrcodeRiskAlert.STATUS_OPEN);
        alert.setOpenKey("100001:CODE:11");
        alert.setTokenHash(tokenService.hash(raw));
        alert.setTokenExpireTime(expiry);
        return alert;
    }
}
