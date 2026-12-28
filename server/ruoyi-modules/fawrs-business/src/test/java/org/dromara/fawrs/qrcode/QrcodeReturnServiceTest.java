package org.dromara.fawrs.qrcode;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.commission.service.StaffCommissionService;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeCodeCycleMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.service.QrcodeReturnService;
import org.dromara.fawrs.risk.service.RiskEvaluationService;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleReturnOrder;
import org.dromara.fawrs.sales.domain.SaleReturnCode;
import org.dromara.fawrs.sales.mapper.SaleReturnCodeMapper;
import org.dromara.fawrs.sales.service.SaleReturnCodePlanner;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class QrcodeReturnServiceTest {

    @Mock private QrcodeUniqueCodeMapper codeMapper;
    @Mock private QrcodeCodeCycleMapper cycleMapper;
    @Mock private QrcodePaymentOrderMapper paymentMapper;
    @Mock private SaleReturnCodeMapper returnCodeMapper;
    @Mock private RiskEvaluationService riskEvaluationService;
    @Mock private StaffCommissionService commissionService;
    @InjectMocks private QrcodeReturnService returnService;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, QrcodeUniqueCode.class);
        TableInfoHelper.initTableInfo(assistant, QrcodeCodeCycle.class);
        TableInfoHelper.initTableInfo(assistant, QrcodePaymentOrder.class);
    }

    private QrcodeUniqueCode code() {
        QrcodeUniqueCode code = new QrcodeUniqueCode();
        code.setId(101L);
        code.setCurrentCycleId(201L);
        code.setStatus(QrcodeUniqueCode.STATUS_CLAIMED);
        return code;
    }

    private QrcodeCodeCycle cycle() {
        QrcodeCodeCycle cycle = new QrcodeCodeCycle();
        cycle.setId(201L);
        cycle.setCodeId(101L);
        cycle.setOrderId(701L);
        cycle.setOrderItemId(901L);
        cycle.setStatus(QrcodeCodeCycle.STATUS_CLAIMED);
        cycle.setRewardOutcome(QrcodeCodeCycle.REWARD_SUCCESS);
        return cycle;
    }

    private SaleOrder order() {
        SaleOrder order = new SaleOrder();
        order.setId(701L);
        return order;
    }

    private SaleReturnOrder returnOrder() {
        SaleReturnOrder order = new SaleReturnOrder();
        order.setId(55L);
        order.setReturnNo("RT1");
        return order;
    }

    private List<SaleReturnCodePlanner.Selection> selections() {
        return List.of(new SaleReturnCodePlanner.Selection(901L, 101L, 201L, "C1"));
    }

    @Test
    void paidCodeCanBeReturnedAndArchivedWithoutDeletingRewardHistory() {
        when(codeMapper.selectOne(any())).thenReturn(code());
        when(cycleMapper.selectById(201L)).thenReturn(cycle());
        when(paymentMapper.selectCount(any())).thenReturn(0L, 1L);
        QrcodePaymentOrder payment = new QrcodePaymentOrder();
        payment.setId(301L);
        payment.setAmountFen(188);
        when(paymentMapper.selectOne(any())).thenReturn(payment);
        when(cycleMapper.update(isNull(), any())).thenReturn(1);

        returnService.apply(order(), returnOrder(), Map.of(901L, 902L), selections(), LocalDateTime.now());

        verify(cycleMapper).update(isNull(), any());
        verify(codeMapper).update(isNull(), any());
        verify(returnCodeMapper).insert(any(SaleReturnCode.class));
        verify(commissionService).assertReturnAllowed(201L);
        verify(commissionService).onReturned(any(), any(), org.mockito.ArgumentMatchers.eq(true), any());
        verify(riskEvaluationService).recordPaidReturn(any(), any(), any(), any(), any(), any());
    }

    @Test
    void processingPaymentBlocksReturnWithoutWritingReturnCode() {
        when(codeMapper.selectOne(any())).thenReturn(code());
        when(cycleMapper.selectById(201L)).thenReturn(cycle());
        when(paymentMapper.selectCount(any())).thenReturn(1L);

        assertThrows(ServiceException.class, () -> returnService.apply(
            order(), returnOrder(), Map.of(901L, 902L), selections(), LocalDateTime.now()));

        verify(returnCodeMapper, never()).insert(any(SaleReturnCode.class));
        verify(codeMapper, never()).update(isNull(), any());
    }
}
