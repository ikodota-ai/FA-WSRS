package org.dromara.fawrs.risk;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.risk.domain.QrcodeRiskAlert;
import org.dromara.fawrs.risk.domain.QrcodeRiskConfig;
import org.dromara.fawrs.risk.domain.QrcodeRiskEvent;
import org.dromara.fawrs.risk.mapper.QrcodeRiskActionMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskAlertMapper;
import org.dromara.fawrs.risk.mapper.QrcodeRiskEventMapper;
import org.dromara.fawrs.risk.service.RiskConfigService;
import org.dromara.fawrs.risk.service.RiskEvaluationService;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleReturnOrder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class RiskEvaluationServiceTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, QrcodeRiskEvent.class);
        TableInfoHelper.initTableInfo(assistant, QrcodeRiskAlert.class);
    }

    @Mock private QrcodeRiskEventMapper eventMapper;
    @Mock private QrcodeRiskAlertMapper alertMapper;
    @Mock private QrcodeRiskActionMapper actionMapper;
    @Mock private RiskConfigService configService;
    @Mock private SalespersonMapper salespersonMapper;
    @Mock private MerchantMapper merchantMapper;
    @Mock private StoreMapper storeMapper;

    private RiskEvaluationService service;
    private QrcodeRiskConfig config;
    private QrcodeUniqueCode code;
    private QrcodeCodeCycle cycle;
    private SaleOrder order;
    private SaleReturnOrder returnOrder;
    private QrcodePaymentOrder payment;
    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        service = new RiskEvaluationService(eventMapper, alertMapper, actionMapper, configService,
            salespersonMapper, merchantMapper, storeMapper);
        config = QrcodeRiskConfig.defaults("100001");
        config.setStaffEnabled("0");
        config.setStoreEnabled("0");

        code = new QrcodeUniqueCode();
        code.setId(11L);
        code.setTenantId("100001");
        code.setUniqueValue("TRACE001");
        cycle = new QrcodeCodeCycle();
        cycle.setId(21L);
        cycle.setCodeId(11L);
        cycle.setReportSalespersonId(31L);
        cycle.setReportMerchantId(41L);
        cycle.setReportStoreId(51L);
        order = new SaleOrder();
        order.setId(61L);
        order.setOrderNo("SO61");
        returnOrder = new SaleReturnOrder();
        returnOrder.setId(71L);
        returnOrder.setReturnNo("SR71");
        payment = new QrcodePaymentOrder();
        payment.setId(81L);
        payment.setAmountFen(188);
        now = LocalDateTime.of(2026, 12, 28, 15, 0);
    }

    @Test
    void duplicateCycleDoesNotCreateAnotherEvent() {
        when(eventMapper.selectCount(any())).thenReturn(1L);

        service.recordPaidReturn(code, cycle, order, returnOrder, payment, now);

        verify(eventMapper, never()).insert(any(QrcodeRiskEvent.class));
        verify(alertMapper, never()).insert(any(QrcodeRiskAlert.class));
    }

    @Test
    void secondUnassignedCodeEventCreatesOneCodeAlert() {
        when(configService.get("100001")).thenReturn(config);
        when(alertMapper.selectOne(any())).thenReturn(null);
        QrcodeRiskEvent first = new QrcodeRiskEvent();
        first.setId(101L);
        QrcodeRiskEvent second = new QrcodeRiskEvent();
        second.setId(102L);
        when(eventMapper.selectList(any())).thenReturn(List.of(first, second));
        when(alertMapper.insert(any(QrcodeRiskAlert.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, QrcodeRiskAlert.class).setId(201L);
            return 1;
        });

        service.recordPaidReturn(code, cycle, order, returnOrder, payment, now);

        ArgumentCaptor<QrcodeRiskAlert> captor = ArgumentCaptor.forClass(QrcodeRiskAlert.class);
        verify(alertMapper).insert(captor.capture());
        QrcodeRiskAlert alert = captor.getValue();
        assertEquals(QrcodeRiskAlert.TYPE_CODE, alert.getType());
        assertEquals(11L, alert.getTargetId());
        assertEquals(2, alert.getTriggerCount());
        assertEquals(2, alert.getThresholdCount());
        assertEquals("100001:CODE:11", alert.getOpenKey());
        assertEquals(QrcodeRiskAlert.STATUS_OPEN, alert.getStatus());
        verify(actionMapper).insert(any(org.dromara.fawrs.risk.domain.QrcodeRiskAction.class));
    }

    @Test
    void existingOpenAlertAppendsInsteadOfCreatingAnother() {
        when(configService.get("100001")).thenReturn(config);
        QrcodeRiskAlert open = new QrcodeRiskAlert();
        open.setId(201L);
        open.setType(QrcodeRiskAlert.TYPE_CODE);
        open.setTriggerCount(2);
        when(alertMapper.selectOne(any())).thenReturn(open);

        service.recordPaidReturn(code, cycle, order, returnOrder, payment, now);

        verify(alertMapper, never()).insert(any(QrcodeRiskAlert.class));
        verify(alertMapper).updateById(any(QrcodeRiskAlert.class));
        verify(actionMapper).insert(any(org.dromara.fawrs.risk.domain.QrcodeRiskAction.class));
    }
}
