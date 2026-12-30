package org.dromara.fawrs.qrcode;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.commission.service.StaffCommissionService;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeCodeCycleMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.service.ClaimOwnerAssignment;
import org.dromara.fawrs.qrcode.service.QrcodeCycleService;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.domain.SaleOrderQrcode;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class QrcodeCycleServiceTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, QrcodeCodeCycle.class);
        TableInfoHelper.initTableInfo(assistant, QrcodeUniqueCode.class);
    }

    @Mock
    private QrcodeCodeCycleMapper cycleMapper;
    @Mock
    private QrcodeUniqueCodeMapper codeMapper;
    @Mock
    private StaffCommissionService commissionService;
    @InjectMocks
    private QrcodeCycleService cycleService;

    @Test
    void createForReportIncrementsCycleAndPointsCodeToNewCycle() {
        QrcodeUniqueCode code = new QrcodeUniqueCode();
        code.setId(88L);
        code.setTenantId("952446");
        code.setReportOperatorType("staff");
        code.setReportOperatorId(66L);
        code.setReportOperatorName("店员甲");

        QrcodeCodeCycle previous = new QrcodeCodeCycle();
        previous.setCycleNo(2);
        when(cycleMapper.selectOne(any())).thenReturn(previous);
        when(cycleMapper.insert(any(QrcodeCodeCycle.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, QrcodeCodeCycle.class).setId(3003L);
            return 1;
        });

        SaleOrder order = new SaleOrder();
        order.setId(701L);
        order.setTenantId("952446");
        order.setMerchantId(71L);
        order.setStoreId(72L);

        SaleOrderItem item = new SaleOrderItem();
        item.setId(901L);

        SaleOrderQrcode link = new SaleOrderQrcode();
        link.setId(501L);

        LocalDateTime now = LocalDateTime.of(2026, 12, 28, 10, 0);
        ClaimOwnerAssignment owner = new ClaimOwnerAssignment(55L, "REPORT_STAFF", 1L, now);

        QrcodeCodeCycle result = cycleService.createForReport(code, order, item, link, owner, now);

        ArgumentCaptor<QrcodeCodeCycle> captor = ArgumentCaptor.forClass(QrcodeCodeCycle.class);
        verify(cycleMapper).insert(captor.capture());
        QrcodeCodeCycle cycle = captor.getValue();
        assertEquals(3, cycle.getCycleNo());
        assertEquals(QrcodeCodeCycle.STATUS_REPORTED, cycle.getStatus());
        assertEquals(QrcodeCodeCycle.REWARD_NONE, cycle.getRewardOutcome());
        assertEquals(701L, cycle.getOrderId());
        assertEquals(901L, cycle.getOrderItemId());
        assertEquals(501L, cycle.getOrderQrcodeId());
        assertEquals(55L, cycle.getReportSalespersonId());
        assertEquals(71L, cycle.getReportMerchantId());
        assertEquals(72L, cycle.getReportStoreId());
        assertEquals(now, cycle.getReportTime());
        assertEquals(3003L, result.getId());
        verify(codeMapper).update(isNull(), any());
        verify(commissionService).onReported(code, order, item, cycle, now);
    }

    @Test
    void requireCurrentRejectsMissingCycle() {
        QrcodeUniqueCode code = new QrcodeUniqueCode();
        code.setId(88L);
        code.setCurrentCycleId(404L);
        when(cycleMapper.selectById(404L)).thenReturn(null);

        ServiceException error = assertThrows(ServiceException.class, () -> cycleService.requireCurrent(code));

        assertTrue(error.getMessage().contains("销售周期不存在"));
    }

    @Test
    void mallSaleDoesNotGenerateInternalStaffCommission() {
        QrcodeUniqueCode code = new QrcodeUniqueCode();
        code.setId(89L);
        code.setTenantId("952446");
        SaleOrder order = new SaleOrder();
        order.setId(702L);
        order.setTenantId("952446");
        order.setBusinessChannel("MALL");
        SaleOrderItem item = new SaleOrderItem();
        item.setId(902L);
        SaleOrderQrcode link = new SaleOrderQrcode();
        link.setId(502L);

        cycleService.createForReport(code, order, item, link, null, LocalDateTime.now());

        verify(commissionService, never()).onReported(any(), any(), any(), any(), any());
    }
}
