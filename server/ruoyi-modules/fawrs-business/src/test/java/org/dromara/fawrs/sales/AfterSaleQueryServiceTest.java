package org.dromara.fawrs.sales;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeCodeCycleMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.sales.domain.SaleReturnCode;
import org.dromara.fawrs.sales.domain.SaleReturnOrder;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.dto.AfterSaleOrderView;
import org.dromara.fawrs.sales.dto.AfterSaleQuery;
import org.dromara.fawrs.sales.mapper.SaleReturnCodeMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.service.AfterSaleQueryService;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class AfterSaleQueryServiceTest {

    @Mock private QrcodeUniqueCodeMapper codeMapper;
    @Mock private QrcodeCodeCycleMapper cycleMapper;
    @Mock private SaleReturnCodeMapper returnCodeMapper;
    @Mock private SaleReturnOrderMapper returnOrderMapper;
    @Mock private SaleOrderMapper orderMapper;
    @Mock private UserScopeService userScopeService;
    @InjectMocks private AfterSaleQueryService afterSaleQueryService;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, QrcodeUniqueCode.class);
        TableInfoHelper.initTableInfo(assistant, SaleReturnCode.class);
        TableInfoHelper.initTableInfo(assistant, SaleReturnOrder.class);
        TableInfoHelper.initTableInfo(assistant, SaleOrder.class);
    }

    @Test
    void reactivateWithoutCycleStillChecksDataScope() {
        QrcodeUniqueCode code = new QrcodeUniqueCode();
        code.setId(101L);
        code.setStatus(QrcodeUniqueCode.STATUS_CLAIMED);
        code.setReturnFlag("1");
        code.setCurrentCycleId(null);
        when(codeMapper.selectOne(any())).thenReturn(code);
        when(userScopeService.current()).thenReturn(UserScope.of(Set.of(), Set.of(999L), Set.of()));

        assertThrows(ServiceException.class,
            () -> afterSaleQueryService.reactivate(101L, "核实为历史异常退货，允许重新激活"));

        verify(codeMapper, never()).update(isNull(), any());
    }

    @Test
    void emptyCodeFilterReturnsEmptyPageWithoutQueryingAllReturns() {
        when(userScopeService.current()).thenReturn(UserScope.unrestricted());
        when(returnCodeMapper.selectList(any())).thenReturn(java.util.List.of());
        AfterSaleQuery query = new AfterSaleQuery();
        query.setCodeValue("NOT-EXISTS");

        TableDataInfo<AfterSaleOrderView> result = afterSaleQueryService.page(query, new PageQuery(10, 1));

        assertEquals(0, result.getTotal());
        verify(returnOrderMapper, never()).selectPage(any(), any());
    }

    @Test
    void businessChannelFiltersReturnOrdersThroughOriginalSales() {
        when(userScopeService.current()).thenReturn(UserScope.unrestricted());
        when(orderMapper.selectList(any())).thenReturn(java.util.List.of());
        AfterSaleQuery query = new AfterSaleQuery();
        query.setBusinessChannel("WAREHOUSE");

        TableDataInfo<AfterSaleOrderView> result = afterSaleQueryService.page(query, new PageQuery(10, 1));

        assertEquals(0, result.getTotal());
        ArgumentCaptor<com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SaleOrder>> captor =
            ArgumentCaptor.forClass(com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper.class);
        verify(orderMapper).selectList(captor.capture());
        assertTrue(captor.getValue().getSqlSegment().contains("business_channel"));
        verify(returnOrderMapper, never()).selectPage(any(), any());
    }
}
