package org.dromara.fawrs.risk;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.risk.domain.QrcodeRiskAlert;
import org.dromara.fawrs.risk.mapper.QrcodeRiskAlertMapper;
import org.dromara.fawrs.risk.service.QrcodeRiskGuard;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class QrcodeRiskGuardTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, QrcodeRiskAlert.class);
    }

    @Mock private QrcodeRiskAlertMapper alertMapper;
    private QrcodeRiskGuard guard;
    private QrcodeUniqueCode code;
    private QrcodeCodeCycle cycle;

    @BeforeEach
    void setUp() {
        guard = new QrcodeRiskGuard(alertMapper);
        code = new QrcodeUniqueCode();
        code.setId(11L);
        code.setTenantId("100001");
        cycle = new QrcodeCodeCycle();
        cycle.setId(21L);
        cycle.setReportSalespersonId(31L);
        cycle.setReportTime(LocalDateTime.of(2026, 12, 28, 12, 0));
    }

    @Test
    void codeFreezeBlocksClaim() {
        when(alertMapper.selectOne(any())).thenReturn(alert(QrcodeRiskAlert.TYPE_CODE,
            QrcodeRiskAlert.ACTION_FREEZE_CODE_CLAIM));

        assertThrows(ServiceException.class, () -> guard.assertClaimAllowed(code, cycle));
    }

    @Test
    void staffBlockAppliesOnlyToCyclesReportedAfterAlert() {
        QrcodeRiskAlert staff = alert(QrcodeRiskAlert.TYPE_STAFF,
            QrcodeRiskAlert.ACTION_BLOCK_NEW_CLAIMS);
        staff.setCreateTime(LocalDateTime.of(2026, 12, 28, 13, 0));
        when(alertMapper.selectOne(any())).thenReturn(null, staff);

        assertDoesNotThrow(() -> guard.assertClaimAllowed(code, cycle));

        cycle.setReportTime(LocalDateTime.of(2026, 12, 28, 14, 0));
        assertThrows(ServiceException.class, () -> guard.assertClaimAllowed(code, cycle));
    }

    @Test
    void commissionFreezeAloneDoesNotBlockCustomerClaim() {
        QrcodeRiskAlert staff = alert(QrcodeRiskAlert.TYPE_STAFF,
            QrcodeRiskAlert.ACTION_FREEZE_STAFF_COMMISSION);
        when(alertMapper.selectOne(any())).thenReturn(null, staff);

        assertDoesNotThrow(() -> guard.assertClaimAllowed(code, cycle));
    }

    private QrcodeRiskAlert alert(String type, String actions) {
        QrcodeRiskAlert alert = new QrcodeRiskAlert();
        alert.setTenantId("100001");
        alert.setType(type);
        alert.setStatus(QrcodeRiskAlert.STATUS_OPEN);
        alert.setActions(actions);
        alert.setCreateTime(LocalDateTime.of(2026, 12, 28, 13, 0));
        return alert;
    }
}
